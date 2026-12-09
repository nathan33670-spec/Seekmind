# 06 — Qualité, tests et intégration continue

| | |
|---|---|
| **Version** | 1.1 — 12 novembre 2026 (variantes, familles d'applications, packs de langue) |
| **Principe** | Un agent IA ne « voit » pas l'application : un critère d'acceptation n'existe que s'il est vérifié par un test automatisé ou par une procédure manuelle consignée |

## 1. Niveaux de test

| Niveau | Outil | Où | Couvre |
|---|---|---|---|
| **Unitaire JVM** | JUnit 4, Truth, Turbine, coroutines-test | `src/test` de chaque module | Toute la logique pure : anti-rebond, règles de confidentialité, masquage, normalisation, SimHash, découpage, tokenizer, analyse de requête, expressions temporelles, fusion RRF, registre de crédits, vérification de jetons, détection d'entités |
| **JVM avec Android simulé** | Robolectric | `src/test` | ViewModels, construction d'Intents, DataStore |
| **Instrumenté** | AndroidX Test | `src/androidTest`, émulateur en CI | SQLCipher + Room + FTS5, migrations, clé Keystore, ML Kit, ONNX Runtime, WorkManager |
| **Bout en bout** | UI Automator + application de test | `app/src/androidTest` | Le service réel face à des écrans connus (§4) |
| **Interface** | Compose UI Test | `feature/*/src/androidTest` | Écrans, états, accessibilité |
| **Performance** | Microbenchmark, Macrobenchmark | `benchmark/` | Cibles ENF mesurables sur émulateur ou appareil (§6) |
| **Outils** | pytest | `tools/` | Jetons, modèles |
| **Manuel** | Procédure écrite | PR | Ce qui exige un vrai téléphone : batterie, applications tierces, annonce récompensée, téléchargement d'un pack de langue |

## 2. Conventions

- Nom des tests : phrase en anglais entre accents graves — `` `drops the screen when a password field is visible` ``.
- **Doubles plutôt que mocks.** `core:testing` fournit `FakeClock`, `TestDispatchers`, une base en
  mémoire, `FakeEmbeddingEngine` (vecteurs déterministes dérivés d'un hachage) et des fabriques de modèles.
  MockK est réservé aux classes Android finales.
- **Temps virtuel.** Aucun `Thread.sleep` ni `delay` réel dans les tests JVM : `TestScope` et `FakeClock`.
- **Abstraction de l'arbre.** `TreeExtractor` travaille sur l'interface `UiNode` (spec capture §4) ; les
  tests JVM construisent des arbres en Kotlin, sans `AccessibilityNodeInfo`.
- **Fichiers de référence.** Les données de `testdata/` sont produites par des scripts versionnés et
  jamais éditées à la main ; chaque fichier a une empreinte dans `testdata/SHA256SUMS`.
- **Pas de données personnelles réelles** dans les jeux de test.
- Un test instable est corrigé ou supprimé, jamais relancé jusqu'à ce qu'il passe.

## 3. Application de test

Module `:fixtureapp` (identifiant `fr.corsicajack.seekmind.fixture`), installé à côté de l'application en CI.
Chaque activité affiche un contenu fixe, connu des tests.

| Activité | Contenu | Sert à vérifier |
|---|---|---|
| `PlainTextActivity` | Trois paragraphes en français et en anglais avec des mots distinctifs | Capture, recherche par mots-clés |
| `ScrollActivity` | Liste de 200 éléments numérotés | Anti-rebond, déduplication |
| `PasswordActivity` | Texte + champ de mot de passe | EF-PRIV-01 |
| `SecureActivity` | Texte dans une fenêtre `FLAG_SECURE` | EF-PRIV-02 |
| `EditableActivity` | Champ de saisie pré-rempli + texte statique | EF-PRIV-06 |
| `ImageTextActivity` | Image contenant un texte dessiné, sans description | OCR |
| `SensitiveDataActivity` | Numéro de carte et IBAN de test valides, numéro de suivi | Masquage EF-PRIV-07 |
| `WebActivity` | Vue web chargeant du HTML local, avec une barre d'adresse factice identifiée `url_bar` | Extraction d'URL |
| `DeepLinkActivity` | Répond à `https://fixture.seekmind.test/item/{id}` et affiche l'identifiant | Retour à la source |
| `MessagingLikeActivity` | Répond à `smsto:` : l'application de test est alors classée « messageries » | Familles d'applications |

## 4. Tests de bout en bout

### 4.1 Mise en place

```kotlin
// Le service réel doit rester actif pendant que UI Automator pilote l'appareil.
Configurator.getInstance().uiAutomationFlags =
    UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
```

- Activation du service par commande shell dans une règle de test :
  `settings put secure enabled_accessibility_services <appId>/fr.corsicajack.seekmind.engine.capture.SeekMindAccessibilityService`
  puis `settings put secure accessibility_enabled 1`.
- Le test s'exécute dans le processus de l'application : il enregistre le consentement via
  `SettingsRepository`, remplace `CaptureConfig` par une configuration rapide (calme 300 ms, attente
  maximale 1 500 ms) et lit la base par le graphe Hilt.
- Synchronisation : le pipeline expose `CapturePipeline.events: SharedFlow<PipelineEvent>`
  (`Stored(captureId)`, `Dropped(reason)`, `Deduplicated(captureId)`), sans contenu. Les tests attendent
  l'événement, jamais une durée.

### 4.2 Scénarios

| ID | Scénario | Résultat attendu |
|---|---|---|
| E2E-01 | Ouvrir `PlainTextActivity` | `Stored` ; le mot distinctif est trouvé par la recherche lexicale |
| E2E-02 | Ouvrir `PasswordActivity` | `Dropped(PASSWORD_FIELD)` ; aucune ligne en base |
| E2E-03 | Ouvrir `SecureActivity` | `Dropped(SECURE_WINDOW)` |
| E2E-04 | Ouvrir `EditableActivity` | `Stored` ; le texte statique est présent, le texte du champ absent |
| E2E-05 | Ouvrir `ImageTextActivity` | `Stored` avec l'origine OCR ; le texte de l'image est trouvé |
| E2E-06 | Après E2E-05 | Aucun fichier créé ni réécrit hors des fichiers de base de données (comparaison avant/après des chemins, tailles et dates). Seule exception, nommée (décision du porteur, 16 novembre 2026) : `shared_prefs/com.google.mlkit.internal.xml`, tant qu'il ne contient que `ml_sdk_instance_id`, l'identifiant d'installation de ML Kit |
| E2E-07 | Faire défiler `ScrollActivity` pendant 5 s | Au plus 4 captures (configuration rapide) |
| E2E-08 | Ouvrir cinq fois `PlainTextActivity` | Une capture, `seen_count = 5` |
| E2E-09 | Consentement absent | Aucun événement du pipeline |
| E2E-10 | Mémorisation en pause | Aucun événement du pipeline |
| E2E-11 | Application de test exclue dans les réglages | `Dropped(APP_EXCLUDED)` |
| E2E-12 | Ouvrir `SensitiveDataActivity` | Carte et IBAN remplacés par le marqueur de masquage ; numéro de suivi intact |
| E2E-13 | Ouvrir `WebActivity` | L'URL est enregistrée dans la capture |
| E2E-14 | Retour à la source vers `DeepLinkActivity` | L'activité s'ouvre sur le bon identifiant |
| E2E-15 | Récompense avec un fournisseur de publicité factice (liaison Hilt de test) | Annonce vue : solde +5 ; annonce fermée avant la fin : solde inchangé ; aucune annonce : +1 de courtoisie |
| E2E-16 | *(reporté en v1.1)* Pastille d'action contextuelle | — |
| E2E-17 | Lancer le lot d'embeddings (pilote de test WorkManager) | Fragments vectorisés ; une paraphrase retrouve `PlainTextActivity` |
| E2E-18 | Tuer le processus puis rouvrir un écran | Le service reprend et capture |
| E2E-19 | Famille « messageries » désactivée, puis ouvrir `MessagingLikeActivity` | `Dropped(APP_FAMILY_DISABLED)` ; famille réactivée : `Stored` |
| E2E-20 | Variante `ads` : démarrer l'application, capturer un écran, lancer une recherche | Aucun octet émis par l'application (`NetworkSilenceTest`) |
| E2E-21 | Importer un pack de test (`FileModelPackInstaller`) et l'activer | Vecteurs recalculés avec le nouveau modèle ; recherche lexicale disponible pendant le recalcul |

**E2E-18, joué par `adb` (M10-06).** Une instrumentation arrête le paquet à son début et à sa fin : la
mort du processus ne se simule donc pas depuis un test. `scripts/e2e/process-death.sh` déroule le scénario :
1. `ProcessDeathE2ETest#prepare` enregistre le consentement et la seule famille de l'application de test (« messageries ») ;
2. le script active le service, qui démarre un processus sans instrumentation, et ouvre `PlainTextActivity` ;
3. il tue ce processus par `kill -9` (root de l'émulateur), comme le fait le système quand la mémoire manque ;
4. il affiche le lanceur, que SeekMind ignore, puis attend que le système relance SeekMind sous un nouveau numéro
   de processus, et ouvre `EditableActivity` ;
5. `ProcessDeathE2ETest#verify` vérifie dans la base que l'écran ouvert après la mort est mémorisé et que
   celui d'avant est toujours là.

Aucune attente à durée fixe : le script attend la ligne de journal `capture_stored` ou
`capture_deduplicated` du pipeline (builds `debug`), ou le nouveau processus, jusqu'à une échéance. Les
étapes portent `@AdbDriven` et sont exclues des suites (`notAnnotation`). L'arrêt du processus au milieu
d'une capture, d'un lot d'embeddings ou d'une purge ne laisse rien à moitié : chacune de ces écritures
tient en une transaction ([stockage §4](specs/stockage.md)), que SQLite annule si elle n'est pas validée.
`InterruptionTest` le vérifie pour une capture : une base pleine (`PRAGMA max_page_count`) interrompt
l'écriture de ses fragments, et rien n'en reste.

Les tests qui remplacent une liaison (`@HiltAndroidTest`, E2E-15) tournent à part, avec l'application
de test de Hilt (`-Pseekmind.hiltTests=true`, lanceur `SeekMindHiltTestRunner`). La classe de
l'application est choisie une fois par processus : les autres tests de `:app` gardent l'application
réelle, et ceux-là sont exclus de leur exécution (`notAnnotation`). Chaque test `@HiltAndroidTest` crée son propre graphe, or les
singletons du processus qu'il ouvre (DataStore des réglages, base) ne peuvent pas l'être deux fois : un
seul test Hilt par variante, dont les scénarios s'enchaînent.

Matrice : API 30, 34 et 36, variante `ads`. E2E-03 s'appuie sur le code d'erreur système à partir de
l'API 34 et sur l'heuristique d'image noire en API 30 (ADR-0008). La variante `offline` exécute E2E-01,
02 et 15 (sans publicité : crédits quotidiens, `DailyCreditsE2ETest`) ; ses tests tournent sur les
trois niveaux d'API.

### 4.3 Build minifié

R8 réduit et renomme le build `release`. Une classe ou un membre dont JNI, la réflexion ou une
bibliothèque a besoin peut disparaître sans qu'aucun test du build `debug` ne s'en aperçoive (ticket
M10-04). Les tests instrumentés ci-dessus ne peuvent pas tourner tels quels sur ce build : l'APK de
test partage les bibliothèques de l'application, que R8 a retirées ou renommées, et lit ses classes
internes. Il faudrait conserver presque tout le code pour les faire passer, et le contrôle ne vérifierait
plus rien.

Le module `:macrobenchmark` (`com.android.test`) pilote donc l'APK `benchmark` depuis son propre
processus, avec UI Automator, sans partager aucune de ses classes. L'APK `benchmark` est le `release`
signé avec la clé de debug, avec en plus `x86_64` pour les émulateurs. `MinifiedAppTest` :

1. part d'une application sans données (`pm clear`) ;
2. fait toute la présentation : divulgation lue jusqu'au bout et acceptée, familles, service activé
   par commande shell, pas de verrou, pas de pack de langue ;
3. ouvre `PlainTextActivity`, puis la retrouve par la recherche ;
4. ouvre `ImageTextActivity`, puis retrouve par la recherche le texte de son image, lu par l'OCR.

Le parcours passe par Hilt et Compose (chaque écran), Room et SQLCipher (stockage), ML Kit (OCR),
ONNX Runtime (vecteur de la requête) et WorkManager (maintenance planifiée au démarrage). Le test échoue
si l'application affiche une base illisible ou une recherche en échec. Les écrans sont trouvés par leurs
textes anglais, la langue des émulateurs de la CI.

Le même module mesure le démarrage à froid jusqu'à l'écran de recherche (`StartupBenchmark`, ENF-PERF-06 :
`timeToFullDisplayMs`, l'écran de recherche se déclarant dessiné par `ReportDrawn`) et génère le profil de
référence (`BaselineProfileGenerator`, sur le build `nonMinifiedBenchmark` : le profil nomme les classes
comme les sources, et R8 le réécrit à chaque build `release`). Le profil est copié de l'artefact du job dans
`app/src/main/baseline-prof.txt` ; il est régénéré quand le démarrage ou la recherche changent. Les
chiffres de l'émulateur sont indicatifs ; ceux du téléphone de test sont consignés à M10-01.

Job `emulator-minified`, API 36, variantes `offline` puis `ads`. Le plugin Android peut déclarer réussie
une exécution dont l'instrumentation a planté avant le premier test : `scripts/check-test-results.sh`
relit les rapports JUnit et fait échouer le job dans ce cas. Le journal système est contrôlé comme
pour les autres suites (`check-logcat-content.sh`).

## 5. Jeux de référence

| Fichier (`testdata/`) | Produit par | Utilisé par |
|---|---|---|
| `tokenizer_golden_fr.jsonl`, `tokenizer_golden_multi.jsonl` — 1 000 phrases FR/EN et leurs identifiants de jetons, pour chaque modèle | `tools/model/gen_tokenizer_golden.py` | Tests du tokenizer Kotlin : parité exacte ≥ 99,5 % |
| `embedding_golden_fr.json`, `embedding_golden_multi.json` — 50 textes et leurs vecteurs de référence (modèle quantifié, exécuté en Python) | `tools/model/gen_embedding_golden.py` | Tests instrumentés du moteur : cosinus ≥ 0,99 |
| `eval/corpus.jsonl` — environ 300 captures synthétiques réalistes (applications, dates, textes) | `tools/eval/gen_corpus.py` (gabarits déterministes) | Évaluation de la recherche |
| `eval/queries.jsonl` — environ 80 requêtes annotées (type : exact, code, paraphrase, temporel, application ; langue : français, anglais, bilingue) | Rédigées dans `tools/eval/gen_corpus.py`, qui les écrit avec le corpus | Rappel@k, MRR, par modèle |
| `tokens/` — jetons de licence valides, altérés, expirés, mal typés | `tools/license/gen_test_vectors.py` | Tests du vérificateur Kotlin |
| `temporal_cases.tsv` — expression, date de référence, intervalle attendu | Rédigé, versionné | Tests de l'analyseur temporel |
| `sensitive_cases.tsv` — texte, résultat de masquage attendu | Rédigé, versionné | Tests du masquage |

L'évaluation de la recherche tourne sur les émulateurs de la CI avec les vrais modèles, sur la vraie base
chiffrée ([ADR-0011](adr/0011-evaluation-de-la-recherche-sur-emulateur.md)). `SearchEvalDeviceTest`
écrit `search-eval.json` et les lignes `m5_07_*` de logcat. Il échoue sous les seuils d'EF-SRCH-01 à 03 :
en français pour le modèle `fr`, sur tout le jeu pour `multi`.

## 6. Mesures de performance

| Cible | Protocole |
|---|---|
| ENF-PERF-01 | Trace de méthode sur `onAccessibilityEvent` pendant le défilement de `ScrollActivity` ; test instrumenté (`RoutingDeviceTest`, `engine:capture`) qui mesure le temps passé sur le thread principal : 2 000 événements en régime établi, après 500 événements de préchauffage non mesurés, sous `StrictMode`. **Mesure seule** du 99ᵉ centile pendant le développement, décidée par le porteur du projet le 13 novembre 2026 : sur les émulateurs partagés de la CI, le même code varie de 2 à 9 ms. `StrictMode` reste bloquant (aucun accès au disque ni à la base sur le thread principal). **Seuil de 2 ms bloquant sur le téléphone de test** (ticket M10-04) : voir la commande sous ce tableau. |
| ENF-PERF-02 | Durée de `TreeExtractor.extract` enregistrée dans `metric_daily` ; rapport sur dix applications réelles (manuel). |
| ENF-PERF-03, 04 | Microbenchmark sur une base synthétique de 100 000 captures et 100 000 vecteurs générée par `core:testing` (textes tirés des gabarits du corpus, vecteurs pseudo-aléatoires normalisés). |
| ENF-PERF-05 | Mesure de `IngestService.ingest` sur la base chiffrée (`IngestDeviceTest`, `engine:index`) : 1 000 ingestions du corpus synthétique, **en régime établi**, après 300 ingestions de préchauffage non mesurées (APK de test debuggable, code interprété tant que le JIT ne l'a pas compilé). p50, p95, p99 et la part en mémoire sont journalisés. Le module `:benchmark` ne mesure que les modules `core`. **Mesure seule** pendant le développement, décidée par le porteur du projet le 13 novembre 2026 : sur les émulateurs partagés de la CI, le même code varie de 1,6 à 46 ms ; le test journalise la valeur et le respect de la cible sans échouer (ce choix remplace le seuil provisoire de 30 ms du même jour). **Seuil de 15 ms bloquant sur le téléphone de test** (ticket M10-04) : voir la commande sous ce tableau. |
| ENF-PERF-06 | Macrobenchmark de démarrage à froid, avec profil de référence. |
| ENF-BAT-01, 02 | **Manuel**, appareil réel : `dumpsys batterystats --reset`, 24 h d'usage type dont 4 h d'écran, puis `dumpsys batterystats --charged <appId>` ; rapport de la consommation estimée et du temps CPU, réparti par poste avec les compteurs du diagnostic local. Répété avec la mémorisation en pause pour obtenir la différence. Protocole complet : [`docs/mesures/protocole-M10-01.md`](mesures/protocole-M10-01.md). |
| ENF-MEM-01, 02 | `dumpsys meminfo <appId>` au repos après 10 min de capture, puis pendant un lot d'embeddings. |
| ENF-STO-01 | Taille de la base après le scénario de 24 h. |
| ENF-STO-02 | `bundletool get-size total` sur l'AAB (`:app:verifyAdsReleaseBundle`, `:app:verifyOfflineReleaseBundle`). |

**Seuils de performance sur le téléphone de test** (ENF-PERF-01 et 05, ticket M10-04, campagne M10-01).
`RoutingDeviceTest` et `IngestDeviceTest` affirment leur seuil quand l'argument d'instrumentation
`seekmind.enforcePerf=true` est passé. On les exécute sur le build `release` du module, non débogable :

```bash
./gradlew -Pseekmind.testBuildType=release \
  -Pandroid.testInstrumentationRunnerArguments.seekmind.enforcePerf=true \
  :engine:index:connectedReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=fr.corsicajack.seekmind.engine.index.IngestDeviceTest
./gradlew -Pseekmind.testBuildType=release \
  -Pandroid.testInstrumentationRunnerArguments.seekmind.enforcePerf=true \
  :engine:capture:connectedReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=fr.corsicajack.seekmind.engine.capture.routing.RoutingDeviceTest
```

Sans cet argument (CI), les deux valeurs sont mesurées et journalisées seulement. Le démarrage à froid
(ENF-PERF-06) se mesure sur le téléphone avec `:macrobenchmark:connectedAdsBenchmarkAndroidTest`, filtré sur
`StartupBenchmark`, **sans** `androidx.benchmark.suppressErrors` : une batterie faible ou un appareil
déverrouillé restent des erreurs de la mesure.

Les résultats sont consignés dans `docs/mesures/` (un fichier par campagne : appareil, version, chiffres).

## 7. Intégration continue

Workflows et durées : [04 §6](04-prerequis.md#6-intégration-continue). Règles :

- `ci` et `device-tests` sont **requis** pour fusionner dans `main` ; `ci` construit et vérifie les
  deux variantes (`ads` et `offline`).
- Aucun secret n'est nécessaire aux workflows de développement.
- Les rapports (tests, lint, évaluation de la recherche) sont publiés en artefacts.
- Le workflow `device-tests` lance l'émulateur avec l'accélération KVM, installe l'application de test,
  active le service, puis exécute `connectedAdsDebugAndroidTest`.
- Un échec de garde-fou (§10.4 de l'architecture) n'est jamais contourné par une exception dans le script :
  on corrige le code, ou on modifie la règle par un ADR.

## 8. Validation manuelle

Certains tickets portent la mention « Validation manuelle ». La PR contient alors :

```text
Validation manuelle
Appareil : <modèle>, Android <version>
Build : <hash du commit>
Étapes : <liste numérotée>
Résultat : <observé>, <captures d'écran sans donnée personnelle si utile>
```

Protocole de recette des écrans sensibles (à rejouer avant chaque publication) : ouvrir tour à tour une
application bancaire, un gestionnaire de mots de passe, un onglet de navigation privée dans Chrome et
dans Firefox, l'écran de connexion d'un site, puis vérifier dans le journal et dans Réglages →
Diagnostic qu'aucune capture n'a été créée et que les rejets sont comptés.
