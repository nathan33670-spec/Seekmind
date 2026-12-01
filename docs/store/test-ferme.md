# Test fermé

Recrutement et protocole du test fermé de Google Play (ticket M11-05). Il couvre ce que le téléphone de test
du porteur ne peut pas couvrir seul : les versions d'Android 11 à 13 et les surcouches des constructeurs
qui arrêtent les services en arrière-plan ([prérequis §7](../04-prerequis.md#7-matériel-de-test-humain),
risque R-14).

## 1. Recrutement

| Exigence | Nombre minimal | Pourquoi |
|---|---|---|
| Testeurs inscrits pendant quatorze jours consécutifs | **12** (si le compte de développeur y est soumis) | Condition de Google Play pour demander l'accès à la production |
| Appareils sous **Android 11, 12 ou 13** | 3, dont au moins un Android 11 | Détection heuristique des fenêtres sécurisées (ADR-0008), performances plancher |
| Appareils **Samsung** (One UI) | 2 | Mise en veille agressive des services |
| Appareils **Xiaomi** (HyperOS ou MIUI) | 2 | Démarrage automatique et économie d'énergie restrictifs |
| Appareil d'entrée de gamme (4 Go de RAM ou moins) | 1 | Mémoire (ENF-MEM-01, 02) |

Un même testeur peut couvrir plusieurs lignes (par exemple un Samsung sous Android 13). Les testeurs
reçoivent par écrit, avant l'inscription, ce que fait SeekMind (il lit l'écran pour le rendre cherchable,
tout reste sur le téléphone) et ce qu'on attend d'eux.

On ne demande ni ne conserve aucune donnée personnelle des testeurs au-delà de l'adresse d'invitation. Les
retours ne contiennent **aucune capture d'écran de contenu personnel** et aucun texte mémorisé : seulement
des constats et les compteurs de Réglages → Diagnostic, qui sont sans contenu.

## 2. Protocole pour tous les testeurs

1. Installer depuis le lien du test fermé (pas par fichier APK : Android 13 et plus bloquent alors
   l'activation du service, « paramètres restreints »).
2. Faire la présentation jusqu'au bout, activer le service, choisir les familles d'applications.
3. Utiliser le téléphone normalement pendant au moins une semaine, avec au moins une recherche par jour.
4. Signaler : un écran attendu introuvable, un écran qui n'aurait pas dû être mémorisé, un plantage, une
   consommation de batterie anormale (Réglages Android → Batterie).

## 3. Protocole supplémentaire : Android 11 à 13, Samsung, Xiaomi

Ces testeurs déroulent en plus, au début du test puis une seconde fois après une semaine :

1. **Écrans sensibles** ([tests §8](../06-qualite-tests-ci.md#8-validation-manuelle)) : ouvrir tour à tour
   une application bancaire, un gestionnaire de mots de passe, un onglet de navigation privée dans Chrome
   et dans Firefox, l'écran de connexion d'un site. Vérifier ensuite, dans le journal de SeekMind, qu'aucun
   de ces écrans n'apparaît, et noter les rejets comptés dans Réglages → Diagnostic.
2. **Tenue de la mémorisation sur 48 heures** : noter dans Réglages → Diagnostic le nombre de captures et
   l'état du service au début, puis à 24 h et à 48 h, sans ouvrir SeekMind entre-temps. Si le service a été
   arrêté par le système (bandeau « Service désactivé » sur l'écran de recherche), noter quand et suivre la page d'aide
   « Le service s'arrête tout seul » de l'application ; signaler si elle a suffi.
3. Indiquer le modèle, la version d'Android et de la surcouche, et les réglages d'économie d'énergie actifs.

## 4. Recueil et bilan

- Les retours arrivent par le canal de retour de la piste de test de Play ou par l'adresse de contact de la
  fiche ; ils sont reportés dans un tableau (testeur anonymisé, appareil, constat, suite donnée).
- Un écran sensible mémorisé est **bloquant** : correction et nouvelle version avant toute demande de
  production.
- Un arrêt du service par une surcouche est documenté dans la page d'aide si la marque n'y figure pas encore.
- À la fin des quatorze jours, le bilan (nombre de testeurs, appareils couverts, défauts trouvés et
  corrigés) sert au questionnaire d'accès à la production ([publication §6](publication.md#6-demande-daccès-à-la-production)).
