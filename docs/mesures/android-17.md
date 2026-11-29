# Android 16 et 17 — état de SeekMind et points à traiter avant de cibler l'API 37 (M10-08)

| | |
|---|---|
| **Date** | 29 novembre 2026 |
| **Ticket** | [M10-08](../plan/M10-durcissement.md#m10-08--spécificités-des-versions-récentes-dandroid) |
| **Cible actuelle** | `targetSdk = 36` (Android 16), `compileSdk = 37` |
| **Sources** | Pages « Behavior changes » d'Android 17 (toutes les applications, puis applications ciblant l'API 37) et liste des fonctions d'Android 17, sur developer.android.com, consultées le 29 novembre 2026 |

## 1. Protection avancée (traitée par M10-08)

- **Android 16.** Le mode existe (`AdvancedProtectionManager`, API 36), mais il ne touche pas aux
  services d'accessibilité : SeekMind s'active normalement.
- **Android 17.** Une fois le mode actif, les services d'accessibilité qui ne sont pas des « outils
  d'accessibilité » sont révoqués et ne peuvent plus être activés ([conformité §9](../05-conformite-play-store.md#9-restrictions-de-plateforme-à-connaître), risque R-05).
  SeekMind n'est pas un outil d'accessibilité et ne le déclare pas.
- **Traitement.** `AdvancedProtectionState` (`engine:capture`) suit l'état du mode à partir de
  l'API 37, avec la permission normale `QUERY_ADVANCED_PROTECTION_MODE`. `CaptureStatusRepository` en
  tire l'état `ServiceBlocked` ([capture §8](../specs/capture.md#8-état)). L'écran d'activation, le bandeau
  de la recherche et la rubrique Mémorisation des Réglages l'expliquent. Aucun de ces écrans n'ouvre
  les réglages du système, où le service ne pourrait pas être activé : il n'y a donc pas de boucle.
  Si le mode est désactivé, SeekMind le voit sans redémarrer, et l'état redevient `ServiceDisabled`, avec
  « Réactiver ».

## 2. Android 16 (cible actuelle) : vérifications

| Sujet | État dans SeekMind |
|---|---|
| Bord à bord imposé (l'option de refus est ignorée quand l'application cible l'API 36) | `enableEdgeToEdge()` dans `MainActivity` et `LinkActivity`. Les écrans Compose appliquent les marges des barres système (M6-01). |
| Retour prédictif (activé par défaut quand l'application cible l'API 36) | `android:enableOnBackInvokedCallback="true"`. Les retours passent par `BackHandler` de Compose, compatible avec l'animation du système. Aucune activité ne surcharge `onBackPressed`. |
| Grands écrans : orientation et redimensionnement ignorés au-delà de 600 dp | Aucune orientation imposée ni `resizeableActivity="false"` dans le manifeste. Le contenu est limité à 640 dp de large et centré (`ContentWidth`, testé par `ContentWidthTest`, M6-08). |

La vérification sur appareil est reportée à M10-01 (parcours P1 sous Android 16 ou 17, sinon sur émulateur).

## 3. Android 17 : changements pour toutes les applications

| Changement | Effet sur SeekMind |
|---|---|
| Protection avancée et services d'accessibilité | Traité (§1). |
| Nouvelles limites de mémoire par application, selon la RAM, appliquées plus strictement (dépassement : arrêt de l'application) | À mesurer avec M10-02 (mémoire des moteurs ONNX et ML Kit dans le processus du service). C'est le point le plus sensible. |
| Audio en arrière-plan durci | Sans objet : SeekMind ne joue aucun son. |
| Trafic de bouclage entre profils bloqué | Sans objet : aucun échange réseau local. |
| Limite du nombre de clés du Keystore (200 000 tant que l'application ne cible pas l'API 37) | Sans objet : quelques clés (base, verrouillage). |
| Accès restreint aux SMS à usage unique et aux messages chiffrés de bout en bout | Sans objet : aucune permission SMS. Un message affiché à l'écran reste soumis à la porte de confidentialité et aux familles choisies. |

## 4. Points à traiter avant de passer `targetSdk` à 37

| Changement (applications ciblant l'API 37) | Action prévue |
|---|---|
| Grands écrans : l'option de refus des restrictions d'orientation et de taille disparaît | Rien à retirer. Vérifier sur émulateur tablette et pliable l'accueil, la recherche, le détail et la feuille de crédits, en paysage. |
| Certificate Transparency activée par défaut | Seul le SDK publicitaire (`engine:ads`, variante `ads`) ouvre des connexions. Ses serveurs publient leurs certificats ; vérifier une demande d'annonce de test après le changement. |
| Chargement dynamique de code natif : les fichiers chargés par `System.load` doivent être en lecture seule | SeekMind n'appelle pas `System.load`. Les bibliothèques natives (SQLCipher, ONNX Runtime, ML Kit) sont chargées depuis l'APK par `System.loadLibrary`. Les packs de langue ne contiennent que des modèles. Rien à faire, à confirmer par la suite instrumentée. |
| Modification de champs `static final` par réflexion refusée | Aucun usage dans le code. À confirmer pour les dépendances par la suite instrumentée sur le build `release` (M10-04). |
| `MessageQueue` sans verrou | Les tests n'inspectent pas `MessageQueue` par réflexion. Vérifier les outils de test (Espresso, Compose) dans leurs versions du moment. |
| Accès au réseau local soumis à une permission | Sans objet. |
| Nouveaux types de modification de texte des événements d'accessibilité (`getTextChangeTypes`) | Le service ne s'abonne pas à `TYPE_VIEW_TEXT_CHANGED` (`accessibility_service_config.xml`) : aucun effet. |
| Limite mémoire des mises à jour `RemoteViews` | Sans objet : aucun widget. |

Ordre conseillé : passer `targetSdk` à 37 dans une PR dédiée, faire tourner `device-tests` avec un
émulateur API 37 ajouté à la matrice, puis faire la vérification grand écran ci-dessus.
