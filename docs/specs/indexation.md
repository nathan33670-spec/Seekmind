# Spec — Indexation (`engine:index`)

| | |
|---|---|
| **Exigences** | EF-CAP-07, EF-IDX-01 à 03, ENF-PERF-05, ENF-BAT-01 |
| **Dépend de** | `core:database`, `engine:embedding` |
| **Tickets** | M4-01, M4-02, M4-05 |

## 1. Responsabilités

Transformer une `RawCapture` validée par la porte de confidentialité en lignes de base : normaliser,
détecter les quasi-doublons, découper, insérer, puis faire calculer les vecteurs plus tard, par lots.

```kotlin
interface CaptureSink {                       // implémentée par IngestService
    suspend fun ingest(raw: RawCapture): IngestResult
}

sealed interface IngestResult {
    data class Stored(val captureId: Long) : IngestResult
    data class Deduplicated(val captureId: Long) : IngestResult
}
```

`ingest` s'exécute sur le thread `sm-capture` ; les appels sont donc sérialisés.

## 2. Normalisation du texte

`TextNormalizer.normalize(text): String`, Kotlin pur :

1. Fins de ligne : `\r\n`, `\r` seul, U+2028 et U+2029 deviennent `\n`.
2. Suppression des caractères de contrôle (sauf `\n` ; dont U+0002 et U+0003, réservés au surlignage
   des extraits) et des caractères de format invisibles (catégorie `Cf` : largeur nulle, marques et
   isolats de direction, trait d'union conditionnel).
3. Normalisation Unicode NFC, **après** la suppression : un caractère retiré entre une lettre et son
   accent laisserait sinon la composition au passage suivant, et la normalisation ne serait pas
   idempotente.
4. Par ligne : tabulations et espaces multiples réduits à une espace ; espaces de bord retirées.
5. Lignes vides retirées ; lignes strictement identiques dédoublonnées (première occurrence conservée).
6. Troncature à `maxTextChars`, sur une fin de ligne (une première ligne plus longue est coupée, sans
   jamais séparer une paire de substituts).

Le texte est stocké tel quel (casse et accents conservés) ; FTS5 se charge du pliage à l'indexation.

## 3. SimHash

`SimHash.of(text): Long`, Kotlin pur, déterministe.

1. **Mots** : suites de lettres ou de chiffres Unicode, en minuscules, diacritiques retirés.
2. **Traits** : trigrammes de mots consécutifs joints par une espace. Avec moins de trois mots : les mots eux-mêmes.
3. **Hachage** de chaque trait : FNV-1a 64 bits sur ses octets UTF-8.
4. **Accumulation** : pour chaque bit `i` de 0 à 63, `v[i] += 1` si le bit est à 1 dans le hachage, `−1` sinon.
5. **Empreinte** : bit `i` à 1 si `v[i] > 0`.

Similarité de deux empreintes : `1 − distance de Hamming / 64`. Seuil de doublon : similarité ≥ 0,85,
soit **distance ≤ 9**, confirmé au ticket M4-01 (`SimHashThresholdTest`, écrans synthétiques de
12 lignes, 2 000 paires par catégorie) :

| Paires | Médiane | p90 | ≤ 9 |
|---|---|---|---|
| Écrans identiques | 0 | 0 | 100 % |
| Une ligne modifiée | 7 | 11 | 77 % |
| Défilement de 1 à 3 lignes | 9 | 15 | 53 % |
| Écrans sans rapport du corpus (gabarits partagés) | 25 | 30 | 0 % (minimum 13) |
| Textes indépendants | 32 | 37 | 0 % (moyenne 31,7) |

Aucun faux doublon ; la marge entre le seuil et le minimum des écrans sans rapport est de 4. Un seuil
plus haut attraperait plus de défilements au prix de cette marge : il reste à 9.

## 4. Déduplication

Une capture est un doublon d'une capture existante `c` si **toutes** ces conditions sont vraies :

- même `package_name` ;
- `hamming(simhash, c.simhash) ≤ dedupMaxHamming` (9) ;
- `c.last_seen_at ≥ maintenant − dedupRecentMs` (6 h) ;
- `c.first_seen_at ≥ maintenant − dedupSpanMs` (24 h).

Les deux bornes de temps garantissent qu'une capture ne couvre jamais plus de 24 h : les requêtes
temporelles restent justes, et un écran revu le lendemain redevient une capture datée de ce jour.

Candidats : les `dedupWindow` (8) dernières captures du paquet, tenues dans un cache en mémoire par
paquet, rempli à la demande par `CaptureStore.recentHashes`.

Doublon → `CaptureStore.touch(c.id, maintenant)` et `IngestResult.Deduplicated`. Le texte existant n'est
pas modifié.

## 5. Découpage en fragments

`Chunker.split(text): List<ChunkSpan>`, Kotlin pur :

- Regroupement glouton de lignes entières tant que le fragment ne dépasse pas `chunkMaxChars` (800).
- Une ligne plus longue que la limite est coupée à la dernière fin de phrase ou espace avant la limite.
- Au plus `maxChunksPerCapture` (4) fragments ; le texte restant est ignoré pour la recherche sémantique
  (il reste trouvable par mots-clés).
- Chaque fragment est décrit par ses positions `[start, end)` dans le texte de la capture : le texte
  n'est pas dupliqué en base. Les fragments sont contigus : chacun garde la fin de ligne qui le termine,
  si bien que leurs tranches mises bout à bout redonnent exactement le texte couvert, aux lignes
  récurrentes près (§5.1).

Texte soumis au modèle pour un fragment : `"passage: " + titre + " · " + fragment`, le titre étant
`window_title` s'il existe (sinon le préfixe seul).

### 5.1 Lignes récurrentes (M10-03)

Une application répète sur presque tous ses écrans ses barres d'onglets, menus et boutons (« Accueil »,
« Rechercher », « Profil »). Ces lignes tirent tous les vecteurs de l'application vers le même point.
`RecurringLines` (`core:common`) les repère, par application :

- **Mémoire.** Pour chaque paquet, on retient les lignes courtes distinctes de ses `recurringWindow` (50)
  dernières captures stockées. Une ligne courte compte au plus `recurringMaxLineChars` (40) caractères,
  espaces de bord retirés. Les doublons ne comptent pas : ils répètent un écran déjà compté.
- **Ligne récurrente.** C'est une ligne présente dans **plus de** `recurringShare` (60 %) de ces captures,
  à condition qu'au moins `recurringMinCaptures` (10) captures aient été comptées. L'état est celui
  d'avant la capture en cours : la capture n'est comptée qu'après son découpage.
- **Effet.** Une ligne récurrente n'appartient à **aucun fragment** et clôt le fragment qui la précède.
  Elle reste dans le texte stocké, donc dans l'index plein texte et dans l'affichage.
- **Mémoire vive, amorcée depuis la base.** Aucun contenu n'est écrit hors de la base (INV-06). À la
  première capture d'un paquet depuis le démarrage du processus, son historique est relu dans la base :
  le texte de ses `recurringWindow` captures vues le plus récemment (`CaptureStore.recentTexts`, par
  `last_seen_at` : une capture ancienne revue récemment en fait partie), de la plus ancienne
  à la plus récente. Le filtre ne repart donc pas de zéro à chaque démarrage. Au plus 64 paquets sont
  suivis, le moins récemment vu étant oublié en premier, puis relu s'il revient.
  `IngestService.forget()` oublie aussi ces lignes, après toute suppression de captures : l'historique
  est ensuite relu depuis les captures qui restent.
- **Désactivation.** `IndexConfig.recurringLinesFilter = false` redonne exactement le découpage d'avant.
- **Limite connue.** Une ligne de contenu courte et répétée devient récurrente elle aussi, par exemple
  le nom du correspondant en tête d'une conversation longuement suivie. Elle sort des vecteurs, mais
  reste trouvable par mots-clés, et le titre de la fenêtre précède chaque passage. À surveiller pendant
  la campagne M10-01.

## 6. Insertion

Une seule transaction (`CaptureStore.insert`) : la ligne `capture`, l'index FTS5 par déclencheur, les
lignes `chunk` en état « en attente ». À la sortie de la transaction la capture est trouvable par
mots-clés (EF-IDX-01).

Ensuite, hors transaction : si des fragments sont en attente, s'assurer que le travail unique
`embedding-charging` est planifié (§7), par l'interface `EmbeddingScheduler.requestCharging()` ; son
implémentation WorkManager arrive avec `EmbeddingWorker` (M4-05).

Le cache des empreintes par paquet est vidé par `IngestService.forget()` après toute suppression de
captures demandée par l'utilisateur : un nouvel écran ne doit jamais être rattaché à une capture supprimée.

Dans `:app`, les écrans qui suppriment (détail, journal, Réglages › Données) reçoivent le magasin des
captures par `DeletableCaptures`. Après chaque `delete`, `deleteByPackage` ou `deleteByRange`, même en
échec, ce magasin appelle `CaptureForgetting.afterDeletion()`, qui poste `forget()` sur le fil de capture,
le seul qui touche l'`IngestService` de `StoredCaptureSink` (`ForgettingCaptureStoreTest`). « Tout
effacer » n'en a pas besoin : l'application se ferme. La purge par durée et l'éviction par budget de la
maintenance (stockage §6) n'oublient rien : elles suppriment les captures les plus anciennes, hors de la
fenêtre des dernières captures qui alimente les lignes récurrentes.

## 7. Calcul différé des vecteurs

### 7.1 Planification

| Travail WorkManager | Type | Contraintes | Politique |
|---|---|---|---|
| `embedding-periodic` | Périodique, 15 min | Batterie non faible | `KEEP`, planifié au démarrage de l'application et à la connexion du service |
| `embedding-charging` | Unique | En charge | `KEEP`, replanifié tant qu'il reste des fragments en attente |

Aucune contrainte réseau n'est utilisée (elle exigerait une permission réseau).

### 7.2 Exécution (`EmbeddingWorker`)

```text
échéance ← début + 9 min
acquérir le moteur d'embeddings (chargement du modèle)
tant que maintenant < échéance et que le travail n'est pas arrêté :
    si le gouverneur n'autorise pas les embeddings : sortir
    lot ← VectorStore.pendingChunks(32)            -- les plus récents d'abord
    si lot vide : sortir
    vecteurs ← moteur.embedPassages(textes du lot)
    VectorStore.saveEmbeddings(vecteurs quantifiés) -- une transaction
    hors charge : pause de 100 ms entre deux lots
libérer le moteur
```

- Les fragments les plus récents passent d'abord : ce que l'utilisateur vient de voir devient
  cherchable par le sens en priorité.
- Échec sur un fragment : `attempts + 1` ; au troisième, état « en échec » (le fragment reste trouvable
  par mots-clés). Échec de chargement du modèle : `Result.retry()` avec temporisation exponentielle.
- Le travail rend `Result.success()` même s'il reste des fragments : la prochaine période reprend.
- Compteurs de diagnostic : fragments vectorisés, durée médiane par fragment, arrêts par motif.
  `EmbeddingWorker` passe le `BatchReport` de chaque passage au rappel `reported` ; `:app` en écrit dans
  `metric_daily` la durée (`work_embedding_ms`) et les fragments vectorisés (`work_embedding_chunks`).
  La fabrique de travaux de `:app` compte chaque passage d'un travail planifié comme un réveil du
  processus : `wake_embedding`, `wake_maintenance`, et `wake_other_work` pour un travail d'une
  bibliothèque, construit par la fabrique par défaut de WorkManager (M10-01).
  WorkManager est configuré avec `LazyWorkerFactory`, qui ne lit la fabrique du graphe Hilt qu'à la
  construction d'un travail : dans l'application de test Hilt, un travail planifié par un processus
  antérieur peut démarrer le service de tâches de WorkManager avant que la règle de test crée le graphe.
  Dans cette application de test seulement, le travail est alors décliné, sans arrêter le processus :
  l'exécution échoue, un travail périodique reprend à sa période suivante, un travail unique attend sa
  prochaine planification. Dans l'application, un graphe illisible est une vraie panne : l'exception
  n'est pas masquée.

Implémentation (M4-05), paquet `fr.corsicajack.seekmind.engine.index.embedding` :

| Élément | Rôle |
|---|---|
| `EmbeddingBatchRunner` | La boucle ci-dessus, en logique pure, testée sur la JVM. Le modèle est chargé d'abord : s'il ne peut pas l'être, rien n'est compté contre les fragments (`MODEL_UNAVAILABLE`). Le modèle des vecteurs stockés (`VectorStore.modelId`) est ensuite comparé à celui du moteur (§7.3). Le moteur est pris **par lot**, et non pour tout le travail, pour qu'une recherche puisse calculer le vecteur de sa requête entre deux lots. Un lot en échec est repris fragment par fragment : seuls les fragments fautifs voient leur nombre d'essais augmenter, et seulement si le moteur se charge encore ; sinon (moteur fermé entre deux lots, puis impossible à recharger), le travail s'arrête en `MODEL_UNAVAILABLE` sans rien compter contre les fragments. Chaque ligne porte le `modelId` du moteur qui l'a calculée ; si un autre modèle a été activé pendant le travail (lignes écartées par `saveEmbeddings`, ou moteur d'un autre modèle), le travail s'arrête en `MODEL_CHANGED` : aucun vecteur de l'ancien modèle ne reste, et le passage suivant compare de nouveau les modèles (M4-07). |
| `EmbeddingWorker` | Le travail WorkManager, construit par la fabrique de `:app`. `Result.retry()` (temporisation exponentielle) si le modèle ne se charge pas ; sinon `Result.success()`. Le travail en charge ne se replanifie (`APPEND_OR_REPLACE`) que si son échéance l'a arrêté avec des fragments restants : pas quand le gouverneur suspend les embeddings (un successeur repartirait aussitôt, en boucle, tant que le téléphone chauffe en charge ; le travail périodique reprend plus tard), ni quand WorkManager l'arrête (il le relance lui-même). Compteurs dans le journal (`SmLog`, sans contenu). |
| `EmbeddingScheduler` | Les deux travaux du §7.1, sans contrainte réseau, planifiés au démarrage de l'application. |

Le gouverneur (`ThermalGovernor`, [ocr §6](ocr.md)) est un singleton de `:app`, partagé avec la
recherche : il fixe aussi le nombre de fils du moteur.

### 7.3 Changement de modèle

Le modèle actif change dans deux cas : une mise à jour de l'application qui remplace le modèle
embarqué, ou l'activation d'un pack de langue par l'utilisateur ([embeddings §5.3](embeddings.md)).
`EmbeddingEngine.modelId` est comparé à `meta.model_id` au démarrage et à chaque activation, et l'échelle
du codec (`EmbeddingConfig.int8Scale`) à `meta.int8_scale` ([embeddings §6](embeddings.md)). Si l'un des
deux diffère : `VectorStore.resetForModel(modelId)` vide la table des vecteurs et remet tous les
fragments en attente, puis l'échelle est enregistrée.
La recherche par mots-clés n'est pas affectée ; la recherche sémantique revient à mesure que les lots passent.

## 8. Configuration

```kotlin
data class IndexConfig(
    val maxTextChars: Int = 12_000,
    val dedupMaxHamming: Int = 9,
    val dedupWindow: Int = 8,
    val dedupRecentMs: Long = 6 * 3_600_000L,
    val dedupSpanMs: Long = 24 * 3_600_000L,
    val chunkMaxChars: Int = 800,
    val maxChunksPerCapture: Int = 4,
    val embedBatchSize: Int = 32,
    val workerBudgetMs: Long = 9 * 60_000L,
    val interBatchPauseMs: Long = 100,
    val maxAttempts: Int = 3,
    val recurringLinesFilter: Boolean = true,   // §5.1
    val recurringWindow: Int = 50,
    val recurringShare: Double = 0.6,
    val recurringMaxLineChars: Int = 40,
    val recurringMinCaptures: Int = 10,
)
```

## 9. Tests attendus

- **JVM** : `TextNormalizer` (table de cas, idempotence) ; `SimHash` (déterminisme, texte identique →
  distance 0, permutation de deux lignes → distance faible, textes sans rapport → distance proche de 32) ;
  règles de déduplication avec horloge simulée (les quatre conditions) ; `Chunker` (limites, ligne
  longue, plafond, positions exactes) ; `IngestService` avec dépôts factices.
- **Instrumenté** : transaction d'insertion ; `EmbeddingWorker` avec le pilote de test de WorkManager et
  `FakeEmbeddingEngine` (lots, arrêt par le gouverneur, reprise, échecs, changement de modèle).
- **Bout en bout** : E2E-08, E2E-17.
