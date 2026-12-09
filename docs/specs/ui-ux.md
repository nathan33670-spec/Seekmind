# Spec — Interface (`core:designsystem`, `feature:*`, `app`)

| | |
|---|---|
| **Exigences** | EF-ONB, EF-SRCH-05 à 09, EF-LANG, EF-JRN, EF-SET, EF-PRIV-10 à 12, ENF-A11Y-01, ENF-I18N-01, ENF-PERF-06 |
| **Tickets** | M6-01 à M6-09, M8-04 |

## 1. Principes

1. **La recherche est l'écran d'accueil.** Champ de saisie utilisable dès l'ouverture.
2. **La confiance se montre.** L'état de la mémorisation est toujours visible ; pause et suppression
   sont à un tap.
3. **Rien de trompeur.** Le libellé d'un bouton dit ce qu'il fera réellement (retour à la source).
4. **Sobriété.** Material 3, peu d'animations, aucune notification.

Technique : Jetpack Compose, Material 3, Navigation Compose à routes typées, un `ViewModel` par écran
exposant un `StateFlow<UiState>` immuable et recevant des événements (flux unidirectionnel). Aucune
logique métier dans les composables. Vouvoiement dans tous les textes.

## 2. Navigation

```mermaid
flowchart TD
  start((Lancement)) --> lock{Verrouillage actif ?}
  lock -- oui --> gate[Écran de déverrouillage]
  lock -- non --> first{Première utilisation ?}
  gate --> first
  first -- oui --> onb[Présentation] --> disc[Divulgation]
  disc -- "J'accepte" --> fam[Familles d'applications] --> enable[Activer le service] --> ok[Confirmation] --> lockopt[Proposition de verrouillage] --> search
  disc -- "Non merci" --> search
  first -- non --> search[Recherche]
  search <--> journal[Journal]
  search <--> settings[Réglages]
  search --> detail[Détail d'une capture]
  journal --> detail
  search --> paywall[[Feuille de crédits]]
  settings --> sub[Sous-écrans]
```

Barre inférieure à trois destinations : **Recherche**, **Journal**, **Réglages**. `LinkActivity` (liens
`seekmind://`) affiche son résultat puis ouvre l'écran de recherche.

## 3. Écrans

### 3.1 Accueil et consentement (`feature:onboarding`)

| Écran | Contenu | Actions |
|---|---|---|
| Présentation (3 pages) | « Retrouvez tout ce que vous avez vu » ; « Tout reste sur votre téléphone » ; « Vous gardez le contrôle » | Suivant, Passer |
| **Divulgation** | Texte de [05 §4](../05-conformite-play-store.md#4-écran-de-divulgation), défilant | « Non merci », « J'accepte » — ce dernier actif une fois le bas du texte atteint |
| Familles d'applications | « Que voulez-vous mémoriser ? » : navigateurs ; messageries et e-mails ; réseaux sociaux et vidéo ; autres applications. Quatre cases cochées par défaut, avec les icônes de quelques applications installées par famille. Rappel : les mots de passe ne sont jamais mémorisés ; banques et navigation privée sont exclues automatiquement. | Continuer (le choix est enregistré) |
| Activer le service | Trois étapes illustrées : ouvrir les réglages, choisir « SeekMind », activer | « Ouvrir les réglages » → `Settings.ACTION_ACCESSIBILITY_SETTINGS` |
| Confirmation | « La mémorisation est active » | Continuer |
| Verrouillage | « Protéger SeekMind par votre empreinte ou votre code » | Activer (par défaut), Plus tard |
| Pack de langue — seulement si aucune langue du téléphone n'est le français | « La recherche par mots-clés fonctionne dans toutes les langues. Pour chercher aussi par le sens dans votre langue, ajoutez le pack multilingue (118 Mo). » | Télécharger, Plus tard |

Au retour des réglages système (`onResume`), l'état du service est relu : actif → confirmation ; inactif
→ l'écran reste, avec un lien « Je n'y arrive pas » (aide par constructeur).

Le consentement porte la date du tap sur « J'accepte » ; il est enregistré (`version`, `date`) avec le
choix des familles, en une seule écriture, à la validation de l'écran des familles : avant la
redirection vers les réglages système, et jamais l'un sans l'autre (INV-04). Un retour arrière sur
l'écran des familles vaut refus. Sur les pages de présentation, il ferme l'application, et le parcours
reprend au lancement suivant.

Le consentement **publicitaire** n'apparaît pas dans ce parcours : la fenêtre de Google s'affiche à la
première demande de publicité ([monetisation §3.3](monetisation.md)).

Implémentation (M6-02) : `feature:onboarding` (`OnboardingViewModel`, `OnboardingScreen`). La version du
texte est `DISCLOSURE_VERSION` (`core:database`). `Settings.hasCurrentConsent()` est la seule règle du
consentement, appelée par le pipeline de capture, le routeur d'événements et l'état du service : un
consentement d'une version antérieure compte comme absent. Le parcours est montré au premier lancement
(`Settings.onboardingDone`) et rouvert à la divulgation par le bandeau « Activer la mémorisation ». Après
la validation des familles, le retour arrière termine le parcours ; ce qui a été choisi reste enregistré. La
proposition du pack de langue (M6-06) est l'étape `LANGUAGE_PACK`, après le verrouillage, au premier lancement
seulement et si aucune langue du téléphone n'est le français. `onboardingDone` n'est écrit qu'après elle.
« Télécharger » lance le téléchargement par Google Play, qui est donc l'action de l'utilisateur, puis ouvre
les Réglages. Hors Google Play, rien n'est téléchargé : les Réglages proposent l'import d'un fichier.

**Protection avancée (M10-08).** Sous Android 17, quand ce mode est actif, l'écran d'activation ne propose
pas d'ouvrir les réglages, où le service ne pourrait pas être activé. Il explique pourquoi SeekMind ne peut
pas fonctionner et propose « Continuer », qui mène au verrouillage comme après une activation réussie,
sans perdre le consentement ni les familles. Si le mode est désactivé pendant que l'écran est ouvert, les étapes d'activation reviennent.
Dans les Réglages, la rubrique Mémorisation affiche « Service bloqué », sans action.

### 3.2 Recherche (`feature:search`)

De haut en bas :

1. **Bandeau d'état**, seulement si la mémorisation n'est pas active : « Mémorisation en pause —
   Reprendre », « Service désactivé — Réactiver », « Activer la mémorisation » (rouvre la divulgation).
2. **Champ de recherche**, avec à sa droite l'indicateur de crédits ou le badge « Activé ».
3. **Filtres** : pastilles « Période » (Aujourd'hui, Hier, 7 jours, 30 jours, Personnalisée) et
   « Application » (sélecteur des applications présentes dans l'index).
4. **Contenu**, selon l'état :

| État | Affichage |
|---|---|
| Vide (aucune requête) | Recherches récentes ; trois exemples de requêtes ; « Dernière mémorisation il y a 2 min » |
| Recherche en cours | Résultats par mots-clés dès qu'ils arrivent, indicateur discret « Affinage… » |
| Résultats | Liste de cartes ; en tête, les filtres compris dans la requête (« mardi soir », « Instagram ») sous forme de pastilles supprimables |
| Résultats assouplis | Bandeau « Rien trouvé mardi soir — voici d'autres dates » |
| Aucun résultat | Message, suggestions (retirer un filtre, reformuler), mention « Cette recherche ne vous a pas été décomptée » |
| Index sémantique incomplet | Mention « 120 écrans récents en cours d'analyse : la recherche par le sens s'améliore pendant la charge » |
| Sans crédit | Feuille de crédits ([monetisation §6](monetisation.md)) |
| Base indisponible | Écran d'erreur avec « Réinitialiser SeekMind » (ENF-REL-02) |

**Carte de résultat** : icône et nom de l'application ; date relative et heure (« mardi 21:12 ») ;
titre ou hôte de l'URL ; extrait de trois lignes au plus, termes surlignés ; mention « Texte lu dans
l'image » le cas échéant ; « + 3 similaires » si des doublons sont repliés ; bouton de retour à la
source au libellé exact ([retour-source §1](retour-source.md)). Un tap sur la carte ouvre le détail.

**Implémentation (M6-03).** `SearchViewModel` et `SearchScreen` (`feature:search`) ; `SearchStack`
(`:app`) assemble la recherche (`HybridSearcher`) au premier usage, hors du thread principal, retient la
session d'embeddings tant que l'application est au premier plan et libère l'index vectoriel 60 s après
qu'elle l'a quitté. En attendant les tickets suivants :

- la pastille « Personnalisée » (choix de dates) n'est pas encore là : Aujourd'hui, Hier, 7 jours, 30 jours ;
- « Sans crédit » affiche un état vide : la feuille de crédits arrive en M8 ; d'ici là, `EntitlementGate`
  est lié à une implémentation « tout autorisé » ;
- la clé passée à `EntitlementGate` est la requête saisie (minuscules, espaces réduits) et les filtres
  des pastilles ; M8 l'alignera sur `queryKey` de [recherche §9](recherche.md) si besoin ;
- supprimer une pastille d'un filtre compris dans la requête relance la recherche sur le texte sans ses
  expressions, les autres filtres compris étant conservés comme filtres explicites ;
- « Réinitialiser SeekMind » efface tout (base, clé, réglages) après confirmation, puis ferme l'application.
- « Base indisponible » (et son bouton « Réinitialiser SeekMind ») est réservé à une base qui ne s'ouvre
  pas. Une recherche qui échoue pour une autre raison affiche « La recherche a échoué — Réessayer »,
  ou garde les résultats déjà affichés avec un bandeau « Réessayer » : jamais d'action destructrice.

**Bandeau d'état (M6-09).** `CaptureStatusBanner` suit `CaptureStatusRepository` (capture §8). Un état
inconnu ou `Active` n'affiche rien.

| État | Bandeau | Action |
|---|---|---|
| `Paused(until)` | « Mémorisation en pause », ou « … jusqu'à 14:30 » (date et heure si ce n'est pas le jour même) | « Reprendre » : fin de la pause |
| `ServiceDisabled` | « Service désactivé » | « Réactiver » : réglages d'accessibilité du système ; lien « Le service s'arrête tout seul ? » vers la page d'aide |
| `ServiceBlocked` | « Protection avancée activée : Android ne permet pas à SeekMind de mémoriser » | Aucune : les réglages ne permettraient pas d'activer le service (M10-08) |
| `ConsentMissing` | « La mémorisation n'est pas activée » | « Activer la mémorisation » : divulgation (M6-02). Tant qu'elle n'existe pas, le bandeau n'a pas de bouton |

- **Ordre des contrôles.** Le consentement est vérifié en premier (capture §8). « Réactiver » n'ouvre
  donc les réglages du système qu'après la divulgation (conformité §4.1).
- **« Dernière mémorisation il y a … ».** La ligne apparaît dans l'état vide quand la mémorisation est
  active et qu'un écran a été mémorisé depuis le démarrage du processus : « à l'instant », puis en
  minutes, heures et jours. Sinon, rien n'est affiché, plutôt qu'une durée fausse.
- **Page d'aide « Le service s'arrête tout seul »** (`feature:settings`, `ServiceHelpScreen`). Elle
  explique l'arrêt du service et donne les étapes pour Samsung, Xiaomi, Oppo, Huawei, OnePlus et les
  autres téléphones. C'est du texte seulement : aucune permission n'est demandée, et la page n'ouvre
  aucun écran du système.

### 3.3 Détail d'une capture

Application, dates de première et dernière vue, nombre de vues, titre, URL ; texte complet sélectionnable
avec les termes de la recherche surlignés ; actions : retour à la source, copier, partager, supprimer
(avec confirmation) ; liens détectés.

Mise en œuvre (M6-04) :

- **Ouverture.** On ouvre le détail depuis un résultat de recherche ou une ligne du journal. La route ne
  porte que l'identifiant de la capture. Les termes à surligner sont ceux de la dernière recherche. Ils
  restent en mémoire et ne passent ni par la route ni par l'état sauvegardé (INV-06). Depuis le journal,
  rien n'est surligné.
- **Surlignage.** Les termes sont reconnus en début de mot, sans tenir compte de la casse ni des
  accents : ce sont les mots utiles et les codes de la requête analysée.
- **Liens détectés.** Ce sont les adresses `http(s)://` du texte, sans leur ponctuation finale et sans
  doublon, cinq au plus. Un lien ne s'ouvre que si l'utilisateur le touche.
- **Copie.** Le bouton « Copier » et la sélection du texte posent le drapeau
  `ClipDescription.EXTRA_IS_SENSITIVE` sur le presse-papiers. Pour la sélection, le presse-papiers de
  l'écran est enveloppé. Le partage passe par le sélecteur du système.
- **Suppression.** Une confirmation est demandée. La capture disparaît ensuite des résultats affichés et
  du journal : un événement de suppression est partagé entre les écrans. Si la capture n'existe plus,
  l'écran l'indique.
- **Retour à la source** (M7-03). Sur la carte d'un résultat comme dans le détail, le bouton porte le
  libellé du niveau résolu ([retour-source §1](retour-source.md)). « Application introuvable » est
  désactivé, et le résultat n'offre alors pas d'action d'accessibilité. La résolution d'un résultat se
  fait hors du fil principal, une fois par capture et par recherche. Tant qu'elle n'est pas faite, le
  bouton est désactivé et ne promet que l'application (« Ouvrir {application} »). Les liens détectés
  (cinq au plus) viennent de `SourceResolver.linksIn` et s'ouvrent dans le navigateur par défaut,
  `http(s)` seulement.

### 3.4 Journal (`feature:journal`)

Liste regroupée par jour de dernière vue (en-têtes collants : « Aujourd'hui », « Hier », puis le jour
en toutes lettres), une ligne par capture (application, heure, titre de la fenêtre ou première ligne du
texte). Filtre par application (pastilles des applications présentes dans le journal). Suppression par
balayage, ou par l'action d'accessibilité « Supprimer », avec « Annuler » dans une barre
d'information : la ligne est masquée, puis supprimée de la base quand la barre disparaît, quand une
autre ligne est supprimée ou quand l'écran est quitté. Menu de l'en-tête : « Supprimer cette
journée », avec confirmation, qui efface toute capture vue ce jour-là (`deleteByRange`). Chargement par
pages de 50 (curseur `(last_seen_at, id)`), la page suivante étant demandée à 15 lignes de la fin ;
seules les pages atteintes sont en mémoire. Jamais soumis aux crédits : `feature:journal` ne dépend
pas de `engine:monetization`.

### 3.5 Réglages (`feature:settings`)

| Rubrique | Contenu |
|---|---|
| Mémorisation | État ; pause (1 h, jusqu'à demain, sans limite) ; reprise ; relire la divulgation ; retirer le consentement |
| Applications | Les quatre familles, avec interrupteur ; puis la liste des applications lançables avec interrupteur, famille et état par défaut expliqués ; recherche ; liste stricte verrouillée |
| Données | Durée de conservation ; budget de stockage ; espace utilisé, nombre de captures, plus ancienne ; supprimer par période, par application, tout effacer |
| Sécurité | Verrouillage de l'application ; délai de grâce |
| Langues de recherche | Modèle actif ; packs disponibles (taille, état, progression du téléchargement) ; utiliser, supprimer ; import d'un fichier de pack ; avancement de la reconstruction de l'index |
| Recherche | Historique : activer, effacer |
| Activation | Solde ou licence ; coller un code ; retirer l'activation ; « Confidentialité des publicités » lorsque la réglementation l'exige (variante `ads`) |
| Diagnostic | Compteurs du jour et des 7 derniers jours (captures, rejets par motif, temps de calcul par poste, réveils en arrière-plan, vecteurs en attente) ; « Partager le diagnostic » (texte sans contenu) |
| À propos | Version ; politique de confidentialité (ouvre le navigateur) ; licences tierces |

« Tout effacer » demande de saisir le mot « EFFACER », puis ferme l'application sur l'écran d'accueil.

Implémentation (M6-06) : `feature:settings`, une section et un ViewModel par rubrique.

- `MemorisationSettingsViewModel` : retirer le consentement arrête la capture aussitôt, puisque le pipeline
  et le routeur lisent le consentement (INV-04). L'écran propose ensuite d'effacer les données.
- `AppsSettingsViewModel` : l'état de chaque application est donné par `DefaultPrivacyGate.statusOf`, la
  décision même de la porte ([confidentialité §3.3](confidentialite.md)).
  - Un interrupteur n'écrit une règle que si l'état demandé diffère de l'état par défaut. Revenu à l'état
    par défaut, la règle est retirée.
  - La liste stricte et les paquets toujours ignorés sont verrouillés. Mémoriser une application de la
    liste souple demande une confirmation.
- `DataSettingsViewModel` :
  - durées de conservation : 30, 90, 180 et 365 jours, ou sans limite ;
  - budgets : 250 Mo, 500 Mo, 1 Go et 2 Go ;
  - suppressions : la dernière heure, les dernières 24 heures, les 7 ou les 30 derniers jours, ou une
    application.
  - La maintenance suivante lit la durée et le budget dans les réglages.
- `LanguageSettingsViewModel` (sur `LanguagePacks`, que `:app` implémente avec le catalogue) :
  - « Utiliser » demande une confirmation, qui annonce la reconstruction ;
  - l'avancement de la reconstruction est le nombre de fragments en attente, relu toutes les 2 s ;
  - la confirmation de Google Play est demandée depuis l'activité de l'écran ;
  - hors Google Play, un fichier `.smpack` est choisi dans le sélecteur de documents.
- `DiagnosticSettingsViewModel` : il lit les compteurs de `metric_daily`. Seules les clés faites de
  minuscules, de chiffres et de soulignés sont gardées. Le texte partagé, par `ACTION_SEND` à la demande
  de l'utilisateur, se compose de la version, du niveau d'Android, puis de lignes `clé=nombre`. L'écran
  montre en plus, quand ils ne sont pas nuls, le temps de calcul cumulé par poste (lecture de l'écran,
  contrôle des fenêtres protégées, reconnaissance du texte, recherche par le sens), en secondes, et le
  nombre de réveils en arrière-plan ([capture §6.2](capture.md), [indexation §7](indexation.md)).
- À propos : l'URL de la politique de confidentialité est un paramètre de build (`seekmind.privacyPolicyUrl`).
  Les licences tierces sont dans `app/src/main/res/raw/third_party_licences.txt`.
- La liste des applications est une destination à part (`AppsSettingsRoute`).

### 3.6 Verrouillage

`BiometricPrompt` de la plateforme avec `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`, combinaison prise en
charge dès Android 11, le minimum de l'application : aucune bibliothèque n'est nécessaire. Tant que
l'authentification n'a pas réussi, **aucun contenu n'est composé** : seul un écran neutre avec le logo
et « Déverrouiller » existe ; l'invite ne s'ouvre que sur ce bouton.

Le verrou (`AppLock`, dans `:app`) s'applique quand le réglage est actif et que l'appareil a un
verrouillage sécurisé. Il revient au redémarrage du processus et au retour au premier plan après au
moins le délai de grâce en arrière-plan : 5 min par défaut, au choix « immédiatement », 1, 5 ou 15 min.
Une rotation de l'écran n'est pas un passage en arrière-plan. Activer le verrou depuis les réglages
laisse la session en cours ouverte. Si l'appareil n'a pas de verrouillage sécurisé, le réglage est
désactivé avec une explication, et il est relu au retour sur l'écran.

Toutes les activités dérivent de `SecureActivity`, qui pose `FLAG_SECURE` (EF-PRIV-11). Le manifeste
commun retire `com.google.android.gms.common.api.GoogleApiActivity`, activité translucide des services
Google Play apportée par ML Kit : elle n'affiche que la résolution d'un Play Services manquant, que le
modèle embarqué de ML Kit ne demande jamais, et ne pourrait pas poser `FLAG_SECURE`. Seule exception admise
(décision du porteur, 15 novembre 2026) : `com.google.android.play.core.common.PlayCoreDialogWrapperActivity`,
de Play Asset Delivery ([ADR-0012](../adr/0012-composants-exportes-de-play-asset-delivery.md)).
Transparente et non exportée, elle ne fait que lancer la confirmation du Play Store pour un pack de
langue et n'affiche aucun contenu de SeekMind ; la retirer casserait cette confirmation.
Dans la variante `ads` seulement, les activités non exportées du SDK publicitaire sont aussi admises
(décision du porteur, 17 novembre 2026, ticket M8-03) : `com.google.android.gms.ads.AdActivity`,
`OutOfContextTestingActivity`, `NotificationHandlerActivity` et
`com.google.android.play.core.hsdp.service.HsdpShimActivity`. Elles affichent l'annonce ou des écrans de
Google, jamais de contenu de SeekMind ; les retirer risquerait de faire planter le SDK pendant une annonce.
`SecureActivitiesTest` les nomme toutes.

### 3.7 Résultats de `LinkActivity`

| Lien | Succès | Échec |
|---|---|---|
| Activation | Confirmation « Activer SeekMind sur ce téléphone ? » → « SeekMind est activé » | Message précis ([monetisation §5.2](monetisation.md)) |

`LinkActivity` respecte le verrouillage : un lien reçu application verrouillée est traité après
déverrouillage.

## 4. Système de design

- **Couleurs** : couleur dynamique sur Android 12+, palette de marque en repli ; thèmes clair et sombre.
- **Typographie** : échelle Material 3 par défaut ; aucun texte sous 12 sp.
- **Formes et espacements** : grille de 4 dp ; cartes à coins de 16 dp.
- **Composants** (`core:designsystem`) : `StatusBanner`, `SearchField`, `FilterChipRow`, `ResultCard`,
  `HighlightedText`, `AppIcon`, `EmptyState`, `CreditBadge`, `ConfirmDialog`, `SettingRow` (et sa
  variante à interrupteur `SwitchSettingRow`). Ils reçoivent des textes déjà formatés et ne connaissent
  aucun type du domaine : `ResultCard` prend un `ResultCardModel` que l'écran de recherche construit.
- **Icônes** : icônes Material (licence Apache 2.0), en ressources vectorielles de `core:designsystem`
  (`SeekMindIcons`) plutôt que par la bibliothèque d'icônes étendue ; l'icône de l'application reste
  distincte et identifiable (jamais déguisée en outil système).
- **Aperçus** : chaque composant a des aperçus Compose en clair, sombre et police à 200 %.

## 5. Accessibilité et adaptation

- TalkBack : chaque élément interactif a un libellé ; une carte de résultat est lue comme une phrase
  (« Instagram, mardi 21 h 12, … ») ; les actions de la carte sont exposées en actions personnalisées.
- Cibles tactiles ≥ 48 dp ; contraste AA ; aucune information portée par la seule couleur.
- Police jusqu'à 200 % sans troncature bloquante.
- Bord à bord avec gestion des marges système ; geste de retour prédictif.
- Grands écrans : contenu limité à 640 dp de large, centré ; aucune orientation imposée.

Vérification (M6-08) :

- **Tests de variantes** : chaque module d'interface a un test `*VariantsTest` qui affiche ses écrans
  en clair et en sombre, à 100 % et à 200 % de taille de police (`DisplayVariant`).
  - À partir de l'API 34, chaque variante passe les contrôles automatiques d'accessibilité : contraste,
    cibles tactiles, libellés.
  - L'action principale de chaque écran doit rester atteignable.
  - Les écrans qui pourraient dépasser la hauteur de l'écran défilent : étapes de l'accueil, feuille
    de crédits.
- **Largeur du contenu** : `ContentWidthTest` (`core:designsystem`, où vit `ContentWidth`) vérifie la limite de 640 dp sur grand écran, et la
  pleine largeur sur un téléphone.

## 6. Textes

- Toutes les chaînes en ressources, préfixées par module ; français et anglais (ENF-I18N-01).
- Pluriels par `plurals`, avec toutes les quantités de la langue : le français a aussi `many`, et lint
  en fait une erreur (`MissingQuantity`).
- Dates par `java.time`, dans l'ordre de la locale du système et selon le réglage 12/24 h du téléphone :
  `rememberDateFormats()` (`core:designsystem`) tire ses motifs de `DateFormat.getBestDateTimePattern`,
  jamais d'un motif fixe.
- Ton : direct, concret, sans jargon technique (« mémorisation », pas « indexation »).
- Vocabulaire fixe :

| Concept | Français | Anglais |
|---|---|---|
| Capture | « écran mémorisé » | “remembered screen” |
| Service actif | « Mémorisation active » | “Memorisation on” |
| Formule activée | « Activé » | “Activated” |
| Crédit | « recherche » (« 7 recherches restantes ») | “search” |

## 7. Performance

- Démarrage : aucune ouverture du modèle d'embeddings avant la première frappe ; la base est ouverte
  hors thread principal ; profil de référence généré (ticket M10-04).
- Listes : `LazyColumn` avec clés stables ; icônes d'applications chargées hors thread principal et
  mises en cache en mémoire.

## 8. Tests attendus

- **ViewModels (JVM)** : chaque état du tableau du §3.2 ; annulation d'une recherche par la suivante ;
  enchaînement `authorize` → recherche → `commit`.
- **Compose UI** : divulgation (bouton inactif avant la fin du texte, retour arrière = refus) ; parcours
  de refus et réouverture ; carte de résultat (libellés du bouton par niveau de retour) ; verrouillage
  (aucun contenu composé avant authentification) ; réglages (pause, famille désactivée, exclusion
  d'une application, changement de modèle) ; écran des familles (quatre cases cochées, choix enregistré).
- **Accessibilité** : contrôles automatiques d'accessibilité activés dans les tests Compose (sur les
  émulateurs API 34 et 36 : Compose ne les propose qu'à partir d'Android 14) ; passage manuel avec
  TalkBack (M6-08).
- **Captures d'écran de référence** : facultatif en v1.
