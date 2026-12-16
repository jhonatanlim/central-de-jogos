package br.com.jhonatan.centraldejogos

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AlphaAnimation
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity() {

    data class Mode(val id: String, val accent: Int, val dark: Int)

    private val modes = listOf(
        Mode("Turbo", 0xFFFF1744.toInt(), 0xFFB71C1C.toInt()),
        Mode("Equilibrado", 0xFF00B8D4.toInt(), 0xFF006064.toInt()),
        Mode("Economia", 0xFF00C853.toInt(), 0xFF1B5E20.toInt()),
        Mode("Foco total", 0xFFFFAB00.toInt(), 0xFFFF6F00.toInt())
    )

    private lateinit var adapter: GameAdapter
    private lateinit var historyAdapter: HistoryAdapter
    private val handler = Handler(Looper.getMainLooper())

    // Escaneamento: uma varredura por vez, com resultado guardado em cache.
    private val scanExecutor = Executors.newSingleThreadExecutor()
    private val scanGeneration = AtomicInteger(0)
    private val iconCache = ConcurrentHashMap<String, Drawable>()
    private var scanned: Pair<List<AppEntry>, List<AppEntry>>? = null
    private var showOthers = false

    // Atualização do app (veja Updater.kt)
    private val updateExecutor = Executors.newSingleThreadExecutor()
    private var pendingUpdate: Updater.UpdateInfo? = null
    private var updateBusy = false

    private lateinit var splash: View
    private lateinit var splashBar: ProgressBar
    private lateinit var banner: View
    private lateinit var bannerText: TextView
    private lateinit var statToday: TextView
    private lateinit var statWeek: TextView
    private lateinit var statTotal: TextView
    private lateinit var modeRow: LinearLayout
    private lateinit var emptyText: TextView
    private lateinit var btnRescan: MaterialButton
    private lateinit var btnAddGame: MaterialButton
    private lateinit var btnUpdate: MaterialButton
    private lateinit var versionText: TextView
    private lateinit var headerAccent: View

    private var splashHidden = false

    private val uiTicker = object : Runnable {
        override fun run() {
            updateActiveBanner()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        splash = findViewById(R.id.splash)
        splashBar = findViewById(R.id.splashBar)
        banner = findViewById(R.id.activeBanner)
        bannerText = findViewById(R.id.bannerText)
        statToday = findViewById(R.id.statToday)
        statWeek = findViewById(R.id.statWeek)
        statTotal = findViewById(R.id.statTotal)
        modeRow = findViewById(R.id.modeRow)
        emptyText = findViewById(R.id.emptyText)
        btnRescan = findViewById(R.id.btnRescan)
        btnAddGame = findViewById(R.id.btnAddGame)
        btnUpdate = findViewById(R.id.btnUpdate)
        versionText = findViewById(R.id.versionText)
        headerAccent = findViewById(R.id.headerAccent)

        setupSplash()
        setupModeButtons()
        applyMode(currentMode())

        adapter = GameAdapter(emptyList(), ::launchGame, ::onGameLongClick, ::toggleOthers)
        val gamesRecycler = findViewById<RecyclerView>(R.id.gamesRecycler)
        val glm = GridLayoutManager(this, 3)
        glm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return if (adapter.getItemViewType(position) == GameAdapter.TYPE_HEADER) 3 else 1
            }
        }
        gamesRecycler.layoutManager = glm
        gamesRecycler.adapter = adapter

        historyAdapter = HistoryAdapter(emptyList())
        val historyRecycler = findViewById<RecyclerView>(R.id.historyRecycler)
        historyRecycler.layoutManager = LinearLayoutManager(this)
        historyRecycler.adapter = historyAdapter

        btnRescan.setOnClickListener { scanGames(announce = true) }
        btnAddGame.setOnClickListener { showAddDialog() }
        findViewById<MaterialButton>(R.id.btnEndSession).setOnClickListener { endSession() }

        versionText.text = "Versão ${Updater.currentVersionName(this)}"
        btnUpdate.setOnClickListener { onUpdateClicked() }
        checkForUpdate(silent = true)

        scanGames()
        updateStats()
        handler.post(uiTicker)
    }

    override fun onResume() {
        super.onResume()
        updateStats()
        updateActiveBanner()
        // Só atualiza os tempos de jogo a partir do resultado em cache; não escaneia de novo.
        rebuildList()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scanExecutor.shutdownNow()
        updateExecutor.shutdownNow()
        super.onDestroy()
    }

    // ---------- Tela de inicialização ----------

    private fun setupSplash() {
        splash.setOnClickListener { hideSplash() }
        handler.postDelayed({ hideSplash() }, 2200)
    }

    private fun hideSplash() {
        if (splashHidden) return
        splashHidden = true
        val fade = AlphaAnimation(1f, 0f).apply {
            duration = 400
            fillAfter = true
        }
        fade.setAnimationListener(object : android.view.animation.Animation.AnimationListener {
            override fun onAnimationStart(animation: android.view.animation.Animation?) {}
            override fun onAnimationEnd(animation: android.view.animation.Animation?) {
                // Com fillAfter, é preciso limpar a animação para a splash sumir de verdade
                // e parar de interceptar os toques na lista.
                splash.clearAnimation()
                splash.visibility = View.GONE
            }

            override fun onAnimationRepeat(animation: android.view.animation.Animation?) {}
        })
        splash.startAnimation(fade)
    }

    // ---------- Modos ----------

    private fun currentMode(): Mode {
        val id = Store.getMode(this)
        return modes.firstOrNull { it.id == id } ?: modes[0]
    }

    private fun setupModeButtons() {
        modeRow.removeAllViews()
        for (m in modes) {
            val b = MaterialButton(this).apply {
                text = m.id
                textSize = 13f
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.marginEnd = 8
                layoutParams = params
                setOnClickListener {
                    Store.setMode(this@MainActivity, m.id)
                    applyMode(m)
                }
            }
            modeRow.addView(b)
        }
    }

    private fun applyMode(m: Mode) {
        window.statusBarColor = m.dark
        headerAccent.setBackgroundColor(m.accent)
        btnRescan.backgroundTintList = ColorStateList.valueOf(m.accent)
        btnAddGame.backgroundTintList = ColorStateList.valueOf(m.accent)
        btnUpdate.backgroundTintList = ColorStateList.valueOf(m.accent)
        splashBar.indeterminateTintList = ColorStateList.valueOf(m.accent)
        findViewById<MaterialButton>(R.id.btnEndSession).backgroundTintList =
            ColorStateList.valueOf(m.accent)
        for (i in 0 until modeRow.childCount) {
            val b = modeRow.getChildAt(i) as MaterialButton
            val mode = modes[i]
            if (mode.id == m.id) {
                b.backgroundTintList = ColorStateList.valueOf(mode.accent)
                b.setTextColor(Color.WHITE)
            } else {
                b.backgroundTintList = ColorStateList.valueOf(0xFF222838.toInt())
                b.setTextColor(0xFFCCCCCC.toInt())
            }
        }
    }

    // ---------- Escaneamento ----------

    /**
     * Varre os apps instalados em segundo plano, uma varredura por vez. Os ícones ficam em cache
     * (só são carregados na primeira vez) e a lista só é redesenhada quando muda de verdade.
     */
    private fun scanGames(announce: Boolean = false) {
        val generation = scanGeneration.incrementAndGet()
        btnRescan.isEnabled = false
        btnRescan.text = "Escaneando..."

        scanExecutor.execute {
            val result = try {
                val detected = GameScanner.scan(this)
                val pm = packageManager
                for (e in detected.first + detected.second) {
                    if (iconCache.containsKey(e.pkg)) continue
                    try {
                        iconCache[e.pkg] = pm.getApplicationIcon(e.pkg)
                    } catch (ex: Exception) {
                        // sem ícone: o adapter usa o ícone padrão
                    }
                }
                detected
            } catch (ex: Exception) {
                null
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                // Se já existe uma varredura mais nova na fila, ela é quem atualiza a tela.
                if (generation != scanGeneration.get()) return@runOnUiThread

                btnRescan.isEnabled = true
                btnRescan.text = "Escanear novamente"

                if (result == null) {
                    Toast.makeText(this, "Não consegui escanear os apps", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                scanned = result
                val gameCount = rebuildList()
                if (announce) {
                    Toast.makeText(this, "Escaneamento concluído: $gameCount jogos", Toast.LENGTH_SHORT)
                        .show()
                }
            }
        }
    }

    /**
     * Monta a lista a partir do último escaneamento (em cache), aplicando jogos ocultos,
     * jogos manuais e tempos de jogo. É barata, então pode rodar sempre que algo mudar.
     * Devolve a quantidade de jogos visíveis.
     */
    private fun rebuildList(): Int {
        val (games, others) = scanned ?: return 0
        val hidden = Store.getHidden(this)
        val manual = Store.getManualGames(this)
            .filter { it.pkg !in hidden }
            .map { AppEntry(it.pkg, it.label, true, manual = true) }

        val visibleGames = (games + manual).filter { it.pkg !in hidden }.distinctBy { it.pkg }
        val gamePkgs = visibleGames.map { it.pkg }.toSet()
        // Um jogo adicionado manualmente não aparece de novo em "Outros apps".
        val visibleOthers = others.filter { it.pkg !in hidden && it.pkg !in gamePkgs }

        val playTimes = HashMap<String, Long>()
        for (s in Store.getSessions(this)) {
            playTimes[s.pkg] = (playTimes[s.pkg] ?: 0L) + (s.end - s.start)
        }
        fun gameItem(e: AppEntry) = ListItem.Game(e, iconCache[e.pkg], playTimes[e.pkg] ?: 0L)

        val items = mutableListOf<ListItem>()
        if (visibleGames.isNotEmpty()) {
            items.add(ListItem.Header("Jogos (${visibleGames.size})"))
            visibleGames.forEach { items.add(gameItem(it)) }
        }
        if (visibleOthers.isNotEmpty()) {
            items.add(
                ListItem.Header(
                    "Outros apps (${visibleOthers.size})",
                    expandable = true,
                    expanded = showOthers
                )
            )
            // Recolhida por padrão: desenhar todos os apps do aparelho de uma vez deixava o app pesado.
            if (showOthers) visibleOthers.forEach { items.add(gameItem(it)) }
        }

        adapter.update(items)
        emptyText.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        return visibleGames.size
    }

    private fun toggleOthers() {
        showOthers = !showOthers
        rebuildList()
    }

    // ---------- Atualização do app ----------

    private fun updateButtonLabel(): String {
        val info = pendingUpdate
        return if (info != null) "Atualizar agora (versão ${info.versionCode})" else "Verificar atualização"
    }

    /** Consulta o GitHub. Com [silent] = true (ao abrir o app) só avisa se houver versão nova. */
    private fun checkForUpdate(silent: Boolean) {
        if (updateBusy) return
        updateBusy = true
        btnUpdate.isEnabled = false
        btnUpdate.text = "Verificando..."

        updateExecutor.execute {
            val result = Updater.fetchLatest(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                updateBusy = false
                btnUpdate.isEnabled = true
                pendingUpdate = result.info
                btnUpdate.text = updateButtonLabel()
                when {
                    result.info != null -> Toast.makeText(
                        this, "Nova versão disponível. Toque em Atualizar agora.", Toast.LENGTH_LONG
                    ).show()
                    silent -> {}
                    result.error != null -> Toast.makeText(
                        this, "Não consegui verificar: ${result.error}", Toast.LENGTH_LONG
                    ).show()
                    else -> Toast.makeText(
                        this, "Você já está na versão mais recente", Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun onUpdateClicked() {
        if (updateBusy) return
        val info = pendingUpdate
        if (info == null) {
            checkForUpdate(silent = false)
            return
        }
        if (!Updater.canInstall(this)) {
            Toast.makeText(
                this,
                "Permita instalar apps por aqui e toque em Atualizar de novo.",
                Toast.LENGTH_LONG
            ).show()
            startActivity(Updater.installPermissionIntent(this))
            return
        }
        downloadAndInstall(info)
    }

    private fun downloadAndInstall(info: Updater.UpdateInfo) {
        updateBusy = true
        btnUpdate.isEnabled = false
        btnUpdate.text = "Baixando..."

        updateExecutor.execute {
            var error: String? = null
            try {
                val apk = Updater.download(this, info) { percent ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) btnUpdate.text = "Baixando $percent%"
                    }
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) btnUpdate.text = "Instalando..."
                }
                Updater.install(this, apk)
            } catch (ex: Exception) {
                error = ex.message ?: "erro desconhecido"
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                updateBusy = false
                btnUpdate.isEnabled = true
                btnUpdate.text = updateButtonLabel()
                if (error != null) {
                    Toast.makeText(this, "Falha na atualização: $error", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // ---------- Abrir jogo e sessão ----------

    private fun launchGame(entry: AppEntry) {
        val intent = packageManager.getLaunchIntentForPackage(entry.pkg)
        if (intent == null) {
            Toast.makeText(this, "Não consegui abrir ${entry.label}", Toast.LENGTH_SHORT).show()
            return
        }
        val active = Store.getActiveSession(this)
        if (active != null && active.pkg != entry.pkg) {
            endSession()
        }
        SessionService.start(this, entry.pkg, entry.label)
        startActivity(intent)
    }

    private fun endSession() {
        val active = Store.getActiveSession(this) ?: return
        val end = System.currentTimeMillis()
        if (end - active.start >= 5000) {
            Store.addSession(
                this,
                GameSession(active.pkg, active.label, active.start, end, active.mode)
            )
        }
        Store.setActiveSession(this, null)
        SessionService.stop(this)
        updateStats()
        updateActiveBanner()
        rebuildList()
    }

    private fun updateActiveBanner() {
        val active = Store.getActiveSession(this)
        if (active == null) {
            banner.visibility = View.GONE
            return
        }
        banner.visibility = View.VISIBLE
        val elapsed = System.currentTimeMillis() - active.start
        bannerText.text = "Jogando agora: ${active.label} • ${formatDuration(elapsed)}"
    }

    // ---------- Estatísticas ----------

    private fun updateStats() {
        val sessions = Store.getSessions(this)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayStart = cal.timeInMillis
        val weekStart = todayStart - 6L * 24 * 60 * 60 * 1000
        val today = sessions.filter { it.end >= todayStart }.sumOf { it.end - it.start }
        val week = sessions.filter { it.end >= weekStart }.sumOf { it.end - it.start }
        val total = sessions.sumOf { it.end - it.start }
        statToday.text = formatDuration(today)
        statWeek.text = formatDuration(week)
        statTotal.text = formatDuration(total)
        historyAdapter.update(sessions.sortedByDescending { it.end }.take(15))
    }

    // ---------- Adicionar / ocultar ----------

    private fun showAddDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_game, null)
        val nameInput = view.findViewById<EditText>(R.id.addName)
        val pkgInput = view.findViewById<EditText>(R.id.addPkg)
        AlertDialog.Builder(this)
            .setTitle("Adicionar jogo manualmente")
            .setView(view)
            .setPositiveButton("Adicionar") { _, _ ->
                val name = nameInput.text.toString().trim()
                val pkg = pkgInput.text.toString().trim()
                if (pkg.isEmpty()) {
                    Toast.makeText(this, "Informe o pacote do app", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val label = if (name.isEmpty()) pkg else name
                Store.addManualGame(this, ManualGame(label, pkg))
                rebuildList()
                Toast.makeText(this, "Jogo adicionado", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun onGameLongClick(entry: AppEntry) {
        AlertDialog.Builder(this)
            .setTitle(entry.label)
            .setMessage("O que deseja fazer com este jogo?")
            .setPositiveButton("Ocultar da lista") { _, _ ->
                if (entry.manual) Store.removeManualGame(this, entry.pkg)
                else Store.hidePackage(this, entry.pkg)
                rebuildList()
                Toast.makeText(this, "Jogo ocultado da lista", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
