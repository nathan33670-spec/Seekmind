package fr.corsicajack.seekmind.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.corsicajack.seekmind.core.database.settings.Consent
import fr.corsicajack.seekmind.core.database.settings.DISCLOSURE_VERSION
import fr.corsicajack.seekmind.core.database.settings.SettingsRepository
import fr.corsicajack.seekmind.core.model.AppFamily
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The screens of the welcome flow, in their order (docs/specs/ui-ux.md §3.1). */
enum class OnboardingStep { INTRO, DISCLOSURE, FAMILIES, ACTIVATE, CONFIRMED, LOCK, LANGUAGE_PACK, DONE }

/** Where the flow starts: the welcome pages, or the disclosure reopened from the banner (EF-ONB-04). */
enum class OnboardingStart { WELCOME, DISCLOSURE }

data class OnboardingUiState(
    val step: OnboardingStep,
    val introPage: Int = 0,
    val families: Set<AppFamily> = AppFamily.entries.toSet(),
    /** The disclosure was refused (limited mode); only meaningful once [step] is [OnboardingStep.DONE]. */
    val refused: Boolean = false,
    /** « Télécharger » on the language pack screen; only meaningful once [step] is [OnboardingStep.DONE]. */
    val downloadPack: Boolean = false,
    /**
     * The system forbids enabling the service (Advanced Protection, Android 17+): the activation screen
     * explains it and does not send the user to the settings (M10-08).
     */
    val serviceBlocked: Boolean = false,
)

/**
 * The welcome flow (docs/specs/ui-ux.md §3.1, docs/05-conformite-play-store.md §4). The tap on
 * « J'accepte » is timed and kept in memory; the consent and the families are recorded together, in one
 * write, when the families are confirmed: before any redirection to the system settings, and never one
 * without the other, so that no capture can start on families the user did not choose (INV-04).
 * Refusing, closing or going back from the disclosure or the families is a refusal: nothing is recorded
 * but the fact that the flow was gone through.
 */
class OnboardingViewModel(
    private val settings: SettingsRepository,
    start: OnboardingStart,
    serviceEnabled: Flow<Boolean>,
    private val isDeviceSecure: () -> Boolean,
    private val now: () -> Long,
    /**
     * No language of the phone is French: the multilingual pack is offered at the end (docs/specs/embeddings.md
     * §5.4). Nothing is downloaded from here: the choice goes to the caller.
     */
    private val offerLanguagePack: Boolean = false,
    serviceBlocked: Flow<Boolean> = flowOf(false),
) : ViewModel() {
    private val mutable = MutableStateFlow(
        OnboardingUiState(if (start == OnboardingStart.WELCOME) OnboardingStep.INTRO else OnboardingStep.DISCLOSURE),
    )
    val state: StateFlow<OnboardingUiState> = mutable.asStateFlow()

    // The writes of the flow run one after the other: a tap never overtakes the previous one.
    private val writes = Mutex()

    /** Time of the tap on « J'accepte », recorded with the families. */
    private var acceptedAt: Long? = null
    private var enabled = false

    init {
        viewModelScope.launch {
            serviceBlocked.collect { blocked -> mutable.update { it.copy(serviceBlocked = blocked) } }
        }
        viewModelScope.launch {
            serviceEnabled.collect { on ->
                enabled = on
                // Back from the system settings with the service on: the activation is confirmed.
                if (on) {
                    mutable.update {
                        if (it.step ==
                            OnboardingStep.ACTIVATE
                        ) {
                            it.copy(step = OnboardingStep.CONFIRMED)
                        } else {
                            it
                        }
                    }
                }
            }
        }
    }

    fun nextIntroPage() = mutable.update {
        if (it.step != OnboardingStep.INTRO) {
            it
        } else if (it.introPage < INTRO_PAGES - 1) {
            it.copy(introPage = it.introPage + 1)
        } else {
            it.copy(step = OnboardingStep.DISCLOSURE)
        }
    }

    fun skipIntro() = mutable.update {
        if (it.step ==
            OnboardingStep.INTRO
        ) {
            it.copy(step = OnboardingStep.DISCLOSURE)
        } else {
            it
        }
    }

    /** « J'accepte »: the time of the tap is kept; nothing is recorded before the families. */
    fun accept() = write {
        if (mutable.value.step != OnboardingStep.DISCLOSURE) return@write
        acceptedAt = now()
        val families = settings.current().enabledFamilies
        mutable.update { it.copy(step = OnboardingStep.FAMILIES, families = families) }
    }

    /** « Non merci », back or close: limited mode, the disclosure can be reopened at any time. */
    fun refuse() = write {
        if (mutable.value.step != OnboardingStep.DISCLOSURE) return@write
        settings.setOnboardingDone()
        mutable.update { it.copy(step = OnboardingStep.DONE, refused = true) }
    }

    fun toggleFamily(family: AppFamily) = mutable.update {
        if (it.step != OnboardingStep.FAMILIES) it else it.copy(families = it.families.toggled(family))
    }

    /** « Continuer »: the consent and the families, in one write, before the activation screen. */
    fun confirmFamilies() = write {
        val current = mutable.value
        val at = acceptedAt
        if (current.step != OnboardingStep.FAMILIES || at == null) return@write
        settings.acceptConsent(Consent(DISCLOSURE_VERSION, at), current.families)
        val next = if (enabled) OnboardingStep.CONFIRMED else OnboardingStep.ACTIVATE
        mutable.update { it.copy(step = next) }
    }

    /**
     * Whether the activation screen may send the user to the system settings: once the consent and the
     * families are recorded (INV-04), and never where the service cannot be turned on (M10-08).
     */
    fun mayOpenSystemSettings(): Boolean = mutable.value.let {
        it.step == OnboardingStep.ACTIVATE && !it.serviceBlocked
    }

    /** « Continuer » after the confirmation: the lock is offered when the phone has a screen lock. */
    fun continueAfterConfirmation() = write {
        if (mutable.value.step != OnboardingStep.CONFIRMED) return@write
        offerLock()
    }

    /**
     * « Continuer » on the activation screen when Advanced Protection forbids the service (M10-08): the
     * consent and the families are recorded, so the lock is offered as after a confirmed activation.
     */
    fun continueBlocked() = write {
        val current = mutable.value
        if (current.step != OnboardingStep.ACTIVATE || !current.serviceBlocked) return@write
        offerLock()
    }

    private suspend fun offerLock() {
        if (isDeviceSecure()) mutable.update { it.copy(step = OnboardingStep.LOCK) } else finishLocked()
    }

    /** « Activer » or « Plus tard » on the lock screen. */
    fun chooseLock(enabled: Boolean) = write {
        if (mutable.value.step != OnboardingStep.LOCK) return@write
        settings.setLockEnabled(enabled)
        finishLocked()
    }

    /** Back: before the families are confirmed, a refusal; afterwards, the flow ends and what was chosen stays. */
    fun leave() = write {
        when (mutable.value.step) {
            OnboardingStep.DISCLOSURE, OnboardingStep.FAMILIES -> {
                acceptedAt = null
                settings.setOnboardingDone()
                mutable.update { it.copy(step = OnboardingStep.DONE, refused = true) }
            }

            OnboardingStep.INTRO, OnboardingStep.DONE -> Unit

            OnboardingStep.LANGUAGE_PACK -> finish(downloadPack = false)

            else -> finishLocked()
        }
    }

    /** « Télécharger » or « Plus tard » on the language pack screen. */
    fun choosePack(download: Boolean) = write {
        if (mutable.value.step != OnboardingStep.LANGUAGE_PACK) return@write
        finish(downloadPack = download)
    }

    /** After the lock: the language pack when it is offered, else the end. */
    private suspend fun finishLocked() {
        if (offerLanguagePack) {
            mutable.update { it.copy(step = OnboardingStep.LANGUAGE_PACK) }
        } else {
            finish(downloadPack = false)
        }
    }

    private suspend fun finish(downloadPack: Boolean) {
        settings.setOnboardingDone()
        mutable.update { it.copy(step = OnboardingStep.DONE, downloadPack = downloadPack) }
    }

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch { writes.withLock { block() } }
    }

    private fun Set<AppFamily>.toggled(family: AppFamily) = if (family in this) this - family else this + family

    companion object {
        const val INTRO_PAGES = 3
    }
}
