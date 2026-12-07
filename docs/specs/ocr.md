# Spec — OCR et captures d'écran en mémoire (`engine:ocr`)

| | |
|---|---|
| **Exigences** | EF-OCR-01 à 04, EF-PRIV-02, INV-03, ENF-BAT-01 |
| **Tickets** | M0-07 (prototype), M3-01 à M3-05 |
| **Voir aussi** | [ADR-0008](../adr/0008-detection-des-fenetres-securisees.md) |

## 1. Responsabilités

- Obtenir une image de l'écran **en mémoire vive** et garantir sa libération.
- Détecter les fenêtres sécurisées.
- Reconnaître le texte de l'image.
- Décider quand l'OCR vaut son coût, et le suspendre quand l'appareil est chaud ou à court d'énergie.

## 2. Capture d'écran en mémoire

```kotlin
interface ScreenshotSource {
    /**
     * Capture la fenêtre (API 34+) ou l'écran recadré sur la fenêtre (API 30–33), puis exécute [block]
     * avec un bitmap logiciel valide uniquement pendant l'appel.
     */
    suspend fun <T> withScreenshot(windowId: Int, windowBounds: IntRect, block: suspend (Bitmap) -> T): Shot<T>
}

sealed interface Shot<out T> {
    data class Ok<T>(val value: T) : Shot<T>
    data object SecureWindow : Shot<Nothing>
    data object RateLimited : Shot<Nothing>
    data class Failed(val code: Int) : Shot<Nothing>
}
```

Implémentation (`A11yScreenshotSource`) :

| API | Appel | Fenêtre sécurisée |
|---|---|---|
| 34 et plus | `takeScreenshotOfWindow(windowId, executor, callback)` | `onFailure(ERROR_TAKE_SCREENSHOT_SECURE_WINDOW)` → `SecureWindow` |
| 30 à 33 | `takeScreenshot(Display.DEFAULT_DISPLAY, executor, callback)`, puis recadrage sur `windowBounds` | Le système noircit le contenu sécurisé → heuristique d'image noire (§3.2) |

Cycle de vie de l'image, **toujours dans un `try/finally`** :

```kotlin
val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
try {
    // ML Kit lit les pixels : un bitmap matériel ne convient pas, on en fait une copie logicielle.
    val sw = requireNotNull(hw).copy(Bitmap.Config.ARGB_8888, /* isMutable = */ false)
    try { return block(crop(sw)) } finally { sw.recycle() }
} finally {
    hw?.recycle()
    result.hardwareBuffer.close()
}
```

- Si le plus grand côté dépasse 1 600 px, l'image est réduite à 1 600 px avant l'OCR.
- Le système impose un intervalle minimal entre deux captures
  (`ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT`) : 1 000 ms mesurés sous Android 11, 500 ms à partir
  d'Android 14 ([prototype S3](../prototypes/S3-accessibilite.md)). Un limiteur interne garantit au moins 1 000 ms entre
  deux demandes : une demande trop proche **attend** la fin de l'intervalle (1 s au plus), puis part.
  Elle n'est pas refusée, car pour un paquet sondé à chaque capture, un refus rejetterait l'écran
  (§3.3). Une demande refusée par le système compte aussi : le limiteur mesure l'intervalle depuis la
  dernière demande transmise.
- Sous l'API 34, la capture couvre tout l'écran. Si la demande a dû attendre, le pipeline vérifie
  juste avant de l'envoyer que la fenêtre active est toujours celle qu'a admise la porte de
  confidentialité (même `windowId`, donc même paquet). Sinon, aucune image n'est demandée et le
  résultat est `Failed(-3)` : l'écran affiche une autre fenêtre, qui n'est pas passée par la porte
  (INV-05). Le `Debouncer` traitera la nouvelle fenêtre normalement. À partir de l'API 34, la capture
  vise la fenêtre elle-même : cette vérification est inutile.
- L'attente ajoute jusqu'à 1 s à l'étape 6. Le chien de garde (seuil de 10 s) n'est pas concerné,
  mais `capture_step_slow` (seuil de 2 s) peut le refléter : à mesurer pendant M10-01.
- Correspondance des codes d'erreur du système : `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW` → `SecureWindow` ;
  `ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT` → `RateLimited` ; tout autre code → `Failed(code)`. Trois codes
  internes, négatifs pour ne jamais rencontrer ceux du système, complètent `Failed` : `-1` (image
  illisible, ou fenêtre hors de l'écran après recadrage), `-2` (le système n'a pas répondu dans les
  5 s) et `-3` (fenêtre changée pendant l'attente, ci-dessus). Une image qui arrive après l'abandon de l'attente est fermée aussitôt.
- **Interdits** (INV-03) : `Bitmap.compress`, écriture de fichier, `MediaStore`, cache, passage de
  l'image à un autre module. Le bitmap ne sort jamais de `block`.

## 3. Sonde de fenêtre sécurisée

```kotlin
interface SecureWindowProbe {
    suspend fun probe(meta: ScreenMeta, windowBounds: IntRect, needImage: Boolean): ProbeResult
    fun rejects(meta: ScreenMeta, result: ProbeResult): Boolean   // décision du §3.3
}

sealed interface ProbeResult {
    data object Secure : ProbeResult
    data class NotSecure(val ocr: OcrOutcome?) : ProbeResult   // OCR effectué au passage si demandé
    data object Skipped : ProbeResult                          // politique : pas de sonde nécessaire
    data object Unknown : ProbeResult                          // échec technique de la capture
}
```

Une seule capture d'écran sert à la sonde et, si `needImage`, à l'OCR.

### 3.1 API 34 et plus

Sonde à **chaque** capture. `Shot.SecureWindow` → `Secure`. Sans besoin d'OCR, le tampon est fermé
immédiatement, sans copie.

### 3.2 API 30 à 33

Aucune API ne signale une fenêtre sécurisée ; le système en noircit le contenu dans la capture.

- **Quand sonder :** à chaque capture pour les paquets de `OcrConfig.probeAlwaysPackages` (navigateurs
  de `BrowserProfiles` et messageries à contenu éphémère) ; sinon une fois par couple
  `(paquet, activité)` et par 24 h, résultat mémorisé dans la table `secure_probe`.
- **Heuristique d'image noire :** échantillonner une grille de 24 × 24 pixels dans la fenêtre ; si au
  moins 98 % des échantillons ont une luminance d'au plus 8 sur 255 → `Secure`.
- Un résultat `Secure` est mémorisé 10 min pour le couple `(paquet, activité)`.

Un écran réellement noir est pris pour sécurisé : c'est l'erreur sans conséquence. Le cas inverse (fenêtre
sécurisée non détectée) ne peut venir que de la mémorisation de 24 h, d'où la sonde systématique pour
les applications dont l'attribut varie d'un écran à l'autre.

### 3.3 Résultat `Unknown`

Capture impossible (limite de débit signalée par le système, erreur interne) : pour les paquets de
`probeAlwaysPackages`, la capture est **rejetée** (`SECURE_WINDOW`) ; pour les autres, elle se poursuit
sans OCR. Le limiteur interne ne produit plus ce cas : il attend la fin de l'intervalle (§2).

Pour un paquet de `probeAlwaysPackages`, une capture qui échoue pour une raison passagère est demandée une
seconde fois avant de conclure à `Unknown` :

- raisons passagères : le système n'a pas répondu dans les 5 s (`-2`), erreur interne, intervalle du système ;
- refus d'une fenêtre sécurisée, fenêtre disparue ou changée (`-3`), absence d'accès : la réponse est
  définitive ;
- la seconde demande attend l'intervalle du limiteur (§2) ; si elle échoue aussi, la capture est rejetée
  comme avant ;
- dans le pire cas, l'étape 6 dure environ 11 s (deux délais de 5 s et l'intervalle) ; le seuil de
  `capture_stalled` est de 12 s, au-delà de ce cas ;
- **limite connue** : la seconde image peut être prise environ 6 s après la lecture de l'arbre. La
  vérification du `windowId` (§2) garantit la même fenêtre et donc la même application, pas la même page :
  dans un navigateur, une nouvelle page chargée dans le même onglet pourrait être reconnue et fusionnée avec
  le texte et l'adresse de la précédente. Rien ne peut venir d'une autre application. La navigation
  privée reste refusée (fenêtre sécurisée). Fermer ce cas demande de relire le titre ou l'adresse avant la
  seconde demande, ce qui change l'interface entre la capture et la sonde.

Sans cette seconde demande, une page de navigateur statique dont la capture d'écran n'a pas abouti à
temps serait perdue, faute d'événement qui la ferait capturer de nouveau (observé sur l'émulateur API 36,
fenêtre WebView).

`rejects(meta, result)` rend cette décision : vrai pour `Secure`, et pour `Unknown` sur un paquet de
`probeAlwaysPackages`.

### 3.4 Implémentation (M3-02)

Paquet `fr.corsicajack.seekmind.engine.ocr.probe` :

| Élément | Rôle |
|---|---|
| `ScreenshotSecureWindowProbe` | Implémente `SecureWindowProbe`. API 34+ : sans OCR, `ProbeScreenshots.checkWindow` demande la capture et ferme le tampon aussitôt, sans copie ; avec OCR, la même capture sert à la reconnaissance. API 30–33 : heuristique d'image noire, cache `secure_probe` (`SecureProbeStore`, `core:database`). Un écran mémorisé non sécurisé rend `Skipped` pendant 24 h, sauf si son image est prise de toute façon pour l'OCR : l'heuristique est alors refaite, sans coût. Une image noire n'est jamais envoyée à l'OCR. Base fermée : rien n'est mémorisé, chaque capture est sondée. |
| `BlackFrame` | Heuristique du §3.2 : grille de 24 × 24 points au centre des cellules, luminance Rec. 601. |
| `EphemeralMessaging` | Messageries à contenu éphémère. `:app` remplit `OcrConfig.probeAlwaysPackages` avec elles et les navigateurs de `BrowserProfiles`. |


## 4. Reconnaissance

```kotlin
interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap): OcrOutcome
}

data class OcrOutcome(val lines: List<OcrLine>, val durationMs: Long)
data class OcrLine(val text: String, val bounds: IntRect, val confidence: Float?)
```

- Bibliothèque : `com.google.mlkit:text-recognition` (modèle **embarqué**, script latin). Elle tire
  `com.google.android.gms:play-services-mlkit-text-recognition`, qui porte l'API publique
  (`TextRecognizerOptions`) ; l'artefact embarqué fournit le module local (modèle et bibliothèque
  native), qui est celui chargé. Est interdit : déclarer `play-services-mlkit-text-recognition` **sans**
  l'artefact embarqué, ou déclarer la méta-donnée `com.google.mlkit.vision.DEPENDENCIES` (téléchargement
  du modèle par les services Play).
- Un seul `TextRecognizer` pour le processus, fermé à la déconnexion du service. `ConnectedOcrEngine` (`:app`) le crée à
  la première reconnaissance et le ferme quand le service se déconnecte (`ConnectedService.onDisconnected`) ; la
  fermeture attend les reconnaissances en cours.
- **Préchauffage** : à chaque connexion du service (`ConnectedService.onConnected`), `ConnectedOcrEngine` crée le
  reconnaisseur et lui fait lire une petite image blanche (`MlKitOcrEngine.warmUp`, 32 × 32 px, dessinée en
  mémoire et recyclée aussitôt, INV-03), hors du thread principal. La première reconnaissance charge les
  modèles : jusqu'à 8,6 s sur les émulateurs de la CI (M10-04), pendant lesquelles un écran quitté avant sa
  capture d'écran n'était pas lu. Un échec du préchauffage est journalisé par son seul nom de classe ; la
  première vraie reconnaissance charge alors les modèles.
- La `Task` de ML Kit est adaptée en fonction suspendue par `suspendCancellableCoroutine` (pas de
  dépendance supplémentaire).
- Filtrage : lignes d'au moins 3 caractères alphanumériques ; confiance ≥ 0,45 lorsqu'elle est fournie.
- Implémentation (M3-03), paquet `fr.corsicajack.seekmind.engine.ocr.recognition` : `MlKitOcrEngine`
  (reconnaisseur unique, `Task` adaptée) et `OcrLineFilter`
  (`OcrConfig.minLineConfidence`). Les tests sur appareil d'`engine:ocr` exécutent ML Kit : leur
  manifeste retire les mêmes composants de transport que l'application (§4.1).
- Une `Task` de ML Kit ne s'annule pas et lit le bitmap jusqu'à sa fin, alors que l'appelant le recycle
  dès le retour de `recognize` (INV-03). `recognize` attend donc toujours la fin de sa `Task`, même si sa
  coroutine est annulée, et ne relance l'annulation qu'ensuite. `close()` ne libère le reconnaisseur
  qu'une fois les reconnaissances en cours terminées ; un appel ultérieur à `recognize` est refusé.

### 4.1 Télémétrie de ML Kit

ML Kit dépend de `com.google.android.datatransport`, qui déclare `INTERNET` et planifie l'envoi de
statistiques d'usage à Google. SeekMind n'en veut dans aucune variante :

- variante `offline` : la permission est retirée du manifeste fusionné (INV-01) ;
- variante `ads` : la permission existe pour la publicité ; laisser ML Kit s'en servir romprait le
  silence réseau (EF-MON-10) et l'absence de télémétrie (INV-08).

Réglage retenu, établi par le [prototype S2](../prototypes/S2-mlkit-sans-telemetrie.md) : **option B**,
dans les deux variantes. Le manifeste commun retire, par `tools:node="remove"`, les trois composants de
transport : `TransportBackendDiscovery`, `JobInfoSchedulerService` et
`AlarmManagerSchedulerBroadcastReceiver`. Sans `TransportBackendDiscovery`, aucun service d'envoi n'est
enregistré : les statistiques de ML Kit sont écartées avant toute planification.

L'option A (retrait de la seule permission `INTERNET`, variante `offline`) a été mesurée et écartée : en
variante `ads`, ML Kit émettait environ 2 Ko après 100 reconnaissances ; en variante `offline`, l'envoi
échouait en laissant une quarantaine d'erreurs `TransportRuntime` dans le journal.

La variante `offline` retire en outre `ACCESS_NETWORK_STATE`, qu'aucun composant restant n'utilise.

ML Kit écrit dans le stockage privé de l'application un seul fichier hors de la base :
`shared_prefs/com.google.mlkit.internal.xml`. Sa seule clé est `ml_sdk_instance_id`, un identifiant
d'installation de la bibliothèque, réécrit à chaque démarrage du reconnaisseur. Le fichier ne contient
aucun contenu capturé (INV-06). Avec l'option B, rien n'est envoyé, l'identifiant compris. Il est exclu
des sauvegardes, comme tout le stockage (INV-09), et effacé avec l'application. E2E-06 l'admet
nommément, tant qu'il ne contient que cette clé (décision du porteur, 16 novembre 2026). Le plan de la
politique de confidentialité le mentionne ([sécurité §7](../07-securite-vie-privee.md)).

Chaque montée de version de ML Kit rejoue le test `MlKitTelemetryPrototypeTest` (aucun octet émis,
aucune erreur de transport). Si une version future rendait l'option B instable (risque R-11), le moteur
de repli est un modèle de reconnaissance exécuté par ONNX Runtime, déjà embarqué ; `OcrEngine` isole ce
choix.

## 5. Quand lancer l'OCR

```kotlin
class OcrPolicy(private val config: OcrConfig, private val governor: ThermalGovernor, private val clock: Clock) {
    fun shouldOcr(meta: ScreenMeta, extraction: TreeExtraction, treeSimHash: Long): Boolean
}
```

L'OCR est lancé si **toutes** ces conditions sont vraies :

| Condition | Détail |
|---|---|
| L'écran en a besoin | `textChars < 80` **ou** (`textCoverage < 0,15` **et** `textChars < 600`) |
| L'écran n'a pas déjà été lu | `(paquet, treeSimHash)` absent du mémo des 20 derniers OCR |
| Le gouverneur l'autorise | `governor.state.value.allowsOcr` |
| Le budget le permet | ≥ 5 s depuis le dernier OCR, ≤ 6 par minute, ≤ 400 par jour |

Les seuils sont des valeurs de départ ; le ticket M3-04 les ajuste sur dix applications réelles et
consigne les mesures (validation reportée à M10-01, décision du porteur du 15 novembre 2026).

Implémentation (M3-04), paquet `fr.corsicajack.seekmind.engine.ocr.policy` : `OcrPolicy.shouldOcr`
vérifie les conditions dans l'ordre du tableau. Une réponse positive compte dans le budget et entre
dans le mémo : un écran déjà passé à l'OCR n'est pas relu, même si l'OCR n'y a rien trouvé. Quand
**aucune image n'a pu être obtenue** (capture d'écran refusée, fenêtre changée, sonde `Unknown`),
l'étape 6 appelle `OcrPolicy.forget` : l'écran sort du mémo et sera lu à sa prochaine visite. La
tentative reste comptée dans le budget, donc l'intervalle minimal s'applique (décision du porteur du
1er décembre 2026, PR de correction du premier OCR). La minute et le jour sont des fenêtres glissantes sur l'horloge monotone
(`Clock.elapsedRealtime`).

## 6. Gouverneur thermique et énergétique

```kotlin
interface ThermalGovernor {
    val state: StateFlow<GovernorState>
    fun current(): GovernorState      // relu sur l'appareil, pour une décision
}

data class GovernorState(
    val allowsOcr: Boolean,
    val allowsEmbedding: Boolean,
    val embeddingThreads: Int,
    val reason: ThrottleReason?,     // THERMAL, POWER_SAVE, LOW_BATTERY
)
```

| Signal | Source | Effet |
|---|---|---|
| État thermique ≥ `THERMAL_STATUS_MODERATE` | `PowerManager.addThermalStatusListener` | OCR et embeddings suspendus |
| Économie d'énergie | `PowerManager.isPowerSaveMode`, `ACTION_POWER_SAVE_MODE_CHANGED` | OCR et embeddings suspendus |
| Batterie < 15 % hors charge | `ACTION_BATTERY_CHANGED` | OCR et embeddings suspendus |
| En charge | `ACTION_BATTERY_CHANGED` | `embeddingThreads = 4` (sinon 2) |

Les récepteurs sont enregistrés dynamiquement, non exportés. Le gouverneur est partagé avec
`engine:index` (lots d'embeddings) : l'interface `ThermalGovernor`, `GovernorState` et `ThrottleReason`
sont des ports de `core:model` (`port/DevicePorts.kt`), comme `OcrEngine`, pour qu'aucun des deux
moteurs ne dépende de l'autre.

Les décisions (`OcrPolicy.shouldOcr`, début d'un lot d'embeddings et contrôle entre deux lots) lisent `current()`, pas `state`. Sur
API 34+, les diffusions destinées à un processus en cache attendent qu'il en sorte : un processus réveillé
pour un travail verrait encore l'appareil tel qu'il était. `current()` relit la diffusion persistante de
la batterie, l'économie d'énergie et l'état thermique (`AndroidDeviceSignals.refresh`).

Implémentation (M3-04), paquet `fr.corsicajack.seekmind.engine.ocr.policy` :

| Élément | Rôle |
|---|---|
| `GovernorRules` | État pour des signaux donnés. Raison retenue quand plusieurs signaux tiennent : chaleur, puis économie d'énergie, puis batterie. Fils des embeddings : `EmbeddingConfig.threadsCharging` en charge, sinon `threadsDefault`. |
| `AndroidDeviceSignals` | Signaux de l'appareil : écouteur d'état thermique de `PowerManager`, un récepteur non exporté pour `ACTION_POWER_SAVE_MODE_CHANGED` et `ACTION_BATTERY_CHANGED` (diffusion persistante : l'état initial est lu à l'enregistrement). « En charge » signifie branché (`EXTRA_PLUGGED` non nul), que la batterie se remplisse ou non. |
| `SignalThermalGovernor` | `ThermalGovernor` sur un flux de signaux, réels ou simulés dans les tests. |

## 7. Fusion avec le texte de l'arbre

1. Forme de comparaison d'une ligne : minuscules, sans diacritiques, espaces réduits.
2. Une ligne d'OCR est écartée si sa forme de comparaison est contenue dans une ligne de l'arbre, mot pour
   mot (« jeu » n'est pas dans « jeudi »), ou si son recouvrement de mots (Jaccard) avec une ligne de
   l'arbre atteint 0,8.
3. Les lignes d'OCR restantes sont ajoutées après celles de l'arbre, dans l'ordre de lecture : par rangées
   (lignes dont les hauteurs se recouvrent de plus de la moitié), chaque rangée de gauche à droite.
4. `textSource` porte le bit OCR si au moins une ligne d'OCR est conservée.

Implémentation (M3-03) : `OcrMerge.merge(tree, ocr)` rend les lignes fusionnées, les bits de
`textSource` (arbre si l'arbre a des lignes, OCR si une ligne d'OCR est conservée) et le nombre de lignes
d'OCR conservées. Les mots sont les suites de lettres et de chiffres de la forme de comparaison. L'intégration au pipeline relève de M3-05.

## 8. Configuration

```kotlin
data class OcrConfig(
    val minIntervalMs: Long = 5_000,
    val maxPerMinute: Int = 6,
    val maxPerDay: Int = 400,
    val screenshotMinIntervalMs: Long = 1_000,
    val maxImageSidePx: Int = 1_600,
    val lowTextChars: Int = 80,
    val lowCoverage: Float = 0.15f,
    val lowCoverageMaxChars: Int = 600,
    val minLineConfidence: Float = 0.45f,
    val ocrMemoSize: Int = 20,
    val blackSampleGrid: Int = 24,
    val blackLumaMax: Int = 8,
    val blackRatio: Float = 0.98f,
    val probeCacheTtlMs: Long = 24 * 3_600_000L,
    val securePositiveTtlMs: Long = 600_000L,
    val lowBatteryPercent: Int = 15,
    val probeAlwaysPackages: Set<String> = emptySet(),   // rempli à l'injection : navigateurs + messageries
)
```

## 9. Tests attendus

- **JVM** : `OcrPolicy` (table de décision, budgets, mémo) ; fusion (§7) ; gouverneur (transitions) avec sources simulées.
- **Instrumenté** : `OcrEngine` sur trois images de référence générées à l'exécution (texte dessiné sur
  un `Canvas`) ; heuristique d'image noire ; libération : après 200 captures, pas de croissance de la
  mémoire native au-delà d'un seuil.
- **Bout en bout** : E2E-03, 05, 06.
- **Garde-fou** : `scripts/check-forbidden-apis.sh` interdit `compress(`, `FileOutputStream`, `MediaStore`
  et `ImageWriter` dans `engine/ocr` et `engine/capture`, ainsi que les autres voies vers le disque :
  `openFileOutput`, répertoires de cache, `RandomAccessFile`, `FileWriter`, `Files.write`/`newOutputStream`/`copy`,
  `writeBytes(`, `outputStream(`, `bufferedWriter(`, `printWriter(`.
