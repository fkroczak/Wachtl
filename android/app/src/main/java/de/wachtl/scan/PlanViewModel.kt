package de.wachtl.scan

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.wachtl.scan.plan.*
import de.wachtl.scan.wifi.WifiScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.hypot

/** Welcher Schritt der Grundriss-Erfassung gerade dran ist. */
enum class PlanStage {
    /** Noch kein Bild gewählt. */
    Empty,

    /** Bild liegt vor, die vier Ecken des Plans werden angetippt. */
    Corners,

    /** Bild ist entzerrt, zwei Punkte einer bekannten Strecke werden angetippt. */
    Scale,

    /** Maßstab steht, Messpunkte werden aufgenommen. */
    Survey,
}

/** Wonach die Messpunkte eingefärbt werden. */
enum class PlanMetric(val label: String) {
    Overlap("Überlappung"),
    Strength("Empfangsstärke"),
}

data class PlanUiState(
    val stage: PlanStage = PlanStage.Empty,
    val bitmap: Bitmap? = null,
    /** Angetippte Punkte des laufenden Schritts, in Bildpunkten. */
    val taps: List<Pair<Float, Float>> = emptyList(),
    val plan: Plan? = null,
    val metric: PlanMetric = PlanMetric.Overlap,
    /** SSID, auf die sich Überlappung und Stärke beziehen. */
    val ssid: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

class PlanViewModel(app: Application) : AndroidViewModel(app) {

    private val _ui = MutableStateFlow(PlanUiState())
    val ui: StateFlow<PlanUiState> = _ui.asStateFlow()

    init {
        // zuletzt erfassten Grundriss wieder öffnen
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { PlanStore.load(getApplication()) }
            val plan = saved.lastOrNull() ?: return@launch
            val bitmap = withContext(Dispatchers.IO) { PlanStore.loadImage(getApplication(), plan) }
                ?: return@launch
            _ui.value = PlanUiState(
                stage = if (plan.metersPerPixel == null) PlanStage.Scale else PlanStage.Survey,
                bitmap = bitmap,
                plan = plan,
                ssid = plan.ssids().firstOrNull(),
            )
        }
    }

    // ------------------------------------------------------------------ Bild wählen
    fun pickImage(uri: Uri) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = null) }
            val bitmap = withContext(Dispatchers.IO) { Perspective.load(getApplication(), uri) }
            _ui.value = if (bitmap == null) {
                PlanUiState(message = "Das Bild ließ sich nicht öffnen.")
            } else {
                PlanUiState(stage = PlanStage.Corners, bitmap = bitmap)
            }
        }
    }

    // ------------------------------------------------------------------ Antippen
    fun tap(x: Float, y: Float) {
        val state = _ui.value
        when (state.stage) {
            PlanStage.Corners -> if (state.taps.size < 4) {
                _ui.update { it.copy(taps = it.taps + (x to y)) }
            }
            PlanStage.Scale -> if (state.taps.size < 2) {
                _ui.update { it.copy(taps = it.taps + (x to y)) }
            }
            PlanStage.Survey -> addPoint(x, y)
            PlanStage.Empty -> Unit
        }
    }

    fun undoTap() {
        _ui.update { it.copy(taps = it.taps.dropLast(1)) }
    }

    // ------------------------------------------------------------------ Entzerren
    fun applyCorners() {
        val state = _ui.value
        val source = state.bitmap ?: return
        if (state.taps.size != 4) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val warped = withContext(Dispatchers.Default) { Perspective.warp(source, state.taps) }
            if (warped == null) {
                _ui.update {
                    it.copy(busy = false, message = "Die vier Ecken ergeben kein Viereck. Noch einmal.")
                }
                return@launch
            }
            _ui.update {
                it.copy(stage = PlanStage.Scale, bitmap = warped, taps = emptyList(), busy = false, message = null)
            }
        }
    }

    /** Das Bild ist schon gerade: Entzerren überspringen. */
    fun skipCorners() {
        _ui.update { it.copy(stage = PlanStage.Scale, taps = emptyList(), message = null) }
    }

    // ------------------------------------------------------------------ Maßstab
    /** @param meters die reale Länge der angetippten Strecke */
    fun applyScale(meters: Float) {
        val state = _ui.value
        val bitmap = state.bitmap ?: return
        if (state.taps.size != 2 || meters <= 0f) return
        val (a, b) = state.taps
        val pixels = hypot(a.first - b.first, a.second - b.second)
        if (pixels < 1f) {
            _ui.update { it.copy(message = "Die beiden Punkte liegen zu dicht beieinander.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val existing = state.plan
            val id = existing?.id ?: UUID.randomUUID().toString()
            val file = withContext(Dispatchers.IO) {
                PlanStore.saveImage(getApplication(), id, bitmap)
            }
            val plan = Plan(
                id = id,
                name = existing?.name ?: "Grundriss",
                imageFile = file,
                metersPerPixel = meters / pixels,
                points = existing?.points.orEmpty(),
            )
            persist(plan)
            _ui.update {
                it.copy(stage = PlanStage.Survey, plan = plan, taps = emptyList(), busy = false, message = null)
            }
        }
    }

    // ------------------------------------------------------------------ Messpunkte
    private fun addPoint(x: Float, y: Float) {
        val plan = _ui.value.plan ?: return
        val context = getApplication<Application>()
        if (!WifiScanner.hasPermission(context)) {
            _ui.update { it.copy(message = "Für Messpunkte fehlt die Berechtigung für Geräte in der Nähe.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = null) }
            WifiScanner.requestScan(context)
            delay(2500)
            val samples = WifiScanner.lastResults(context).filter { it.ssid.isNotBlank() }.toSamples()
            if (samples.isEmpty()) {
                _ui.update { it.copy(busy = false, message = "Hier war kein WLAN zu hören.") }
                return@launch
            }
            val updated = plan.copy(points = plan.points + SurveyPoint(x, y, samples))
            persist(updated)
            _ui.update {
                it.copy(
                    plan = updated,
                    busy = false,
                    ssid = it.ssid ?: updated.ssids().firstOrNull(),
                )
            }
        }
    }

    fun removeLastPoint() {
        val plan = _ui.value.plan ?: return
        if (plan.points.isEmpty()) return
        val updated = plan.copy(points = plan.points.dropLast(1))
        viewModelScope.launch { persist(updated) }
        _ui.update { it.copy(plan = updated) }
    }

    fun setMetric(metric: PlanMetric) = _ui.update { it.copy(metric = metric) }

    fun setSsid(ssid: String) = _ui.update { it.copy(ssid = ssid) }

    fun clearMessage() = _ui.update { it.copy(message = null) }

    /** Grundriss verwerfen und von vorn beginnen. */
    fun reset() {
        val plan = _ui.value.plan
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                plan?.let { PlanStore.delete(getApplication(), it) }
                PlanStore.save(getApplication(), emptyList())
            }
        }
        _ui.value = PlanUiState()
    }

    private suspend fun persist(plan: Plan) {
        withContext(Dispatchers.IO) { PlanStore.save(getApplication(), listOf(plan)) }
    }
}
