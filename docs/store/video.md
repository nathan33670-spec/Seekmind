# Vidéo de divulgation (M11-04)

Google exige cette vidéo pour toute application qui utilise l'API d'accessibilité hors de l'aide aux
personnes handicapées. Elle se joint à la déclaration d'accessibilité de la Play Console
([conformité §5 et §6](../05-conformite-play-store.md#6-vidéo-de-démonstration)). Ce document donne
l'état de l'application à préparer avant le tournage, le scénario plan par plan, les sous-titres et la
liste de contrôle. Le tournage et la mise en ligne sont faits par le porteur du projet.

## 1. Ce que la vidéo doit montrer

| Élément exigé | Plans |
|---|---|
| Ouverture de l'application | 1 |
| Parcours jusqu'à la divulgation, **texte entier lisible** | 2, 3 |
| Parcours de **refus**, puis réouverture de la divulgation | 4, 5 |
| Consentement jusqu'à l'activation du service | 5, 6, 7 |
| Fonctionnalité centrale utilisant l'accessibilité | 8, 9, 10 |

Une seule prise, sans coupe, sur l'écran d'un appareil réel. Durée visée : 90 à 120 secondes, au plus
3 minutes si la divulgation est lue lentement.

## 2. Préparer l'état du téléphone

1. **Langue du téléphone : anglais.** Les relecteurs de Google lisent l'anglais, et toute l'interface de
   SeekMind est traduite. Une seconde vidéo en français est facultative.
2. **Installation neuve depuis la piste de test interne de Play**, pas par `adb install` : sous Android 13
   et plus, une application installée hors d'un magasin voit son service d'accessibilité bloqué par les
   « paramètres restreints », ce qui ajouterait des écrans hors sujet. Si SeekMind est déjà installé, le
   désinstaller d'abord : la vidéo doit montrer la **première exécution**.
3. **Aucune donnée personnelle à l'écran** : pas de notification (mode Ne pas déranger), fond d'écran
   neutre, aucun compte ni nom visible. Seules la page web publique du plan 8 et la recherche de SeekMind
   apparaissent : il n'y a pas d'autre donnée à préparer. En particulier :
   - **Chrome sans compte connecté** (ni avatar, ni suggestions, ni onglets synchronisés) : un profil
     sans compte suffit. L'article est ouvert dans un **onglet normal** : un onglet de navigation privée
     est exclu par SeekMind, et le plan 9 ne trouverait rien ;
   - **liste des services d'accessibilité neutre** : le plan 7 l'affiche, avec les autres applications
     installées qui en déclarent un. Mieux vaut un téléphone où elle est courte.
4. **Barre d'état propre** (facultatif) : le mode démo d'Android fige l'heure et la batterie.

   ```bash
   adb shell settings put global sysui_demo_allowed 1
   adb shell am broadcast -a com.android.systemui.demo -e command enter
   adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1000
   adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
   adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
   # après le tournage :
   adb shell am broadcast -a com.android.systemui.demo -e command exit
   ```

5. **Page web neutre**, ouverte une fois dans Chrome puis laissée en arrière-plan : l'article de
   Wikipédia en anglais sur le phare d'Ar-Men (en Bretagne). Le nom « Ar-Men » est le mot distinctif cherché au plan 9. Toute autre page publique au mot rare convient.
6. **Enregistrement** : l'enregistreur d'écran du téléphone (réglages rapides), son coupé. Les
   sous-titres sont ajoutés au montage, sans couper la prise.
7. **Tuile « Screen memory »** : ajoutée d'avance aux réglages rapides (crayon → glisser la tuile), pour
   que le plan 10 ne montre pas cette manipulation.

## 3. Scénario plan par plan

| Plan | Durée | À l'écran | Geste |
|---|---|---|---|
| 1 | 5 s | Écran d'accueil du téléphone, icône SeekMind | Tap sur l'icône |
| 2 | 8 s | Trois écrans de présentation | « Next », « Next », « Continue » ; laisser lire chaque écran |
| 3 | 30 s | Divulgation « SeekMind needs to read what is shown on your screen » | **Défilement lent jusqu'en bas**, en marquant une pause sur chaque rubrique : ce que SeekMind lit, pourquoi, ce que deviennent les données, ce qu'il écarte, aucune action à votre place |
| 4 | 8 s | Boutons « No thanks » et « I agree » | Tap sur **« No thanks »** : l'écran de recherche s'ouvre en mode limité, avec le bandeau « Remembering is not turned on » |
| 5 | 12 s | Bandeau « Turn on remembering » | Tap sur le bandeau : la divulgation se rouvre. Défilement rapide jusqu'en bas, puis **« I agree »** |
| 6 | 6 s | « What do you want to remember? » | Laisser les familles proposées, montrer la mention sur les mots de passe et les banques, puis continuer |
| 7 | 18 s | Écran « Turn on SeekMind », puis réglages d'accessibilité d'Android | « Open the settings » → « SeekMind — screen memory » → interrupteur → confirmation d'Android → retour : « Memorisation is on ». Répondre « Later » au verrouillage (le pack de langue n'est pas proposé sur un téléphone en anglais) |
| 8 | 12 s | Chrome, article sur le phare d'Ar-Men | Ouvrir Chrome depuis les applications récentes, faire défiler l'article quelques secondes, puis **le laisser immobile 3 s** : SeekMind mémorise un écran resté stable un instant |
| 9 | 13 s | SeekMind, champ « Search what you have seen » | Revenir dans SeekMind, taper « Ar-Men », montrer le résultat, puis tap sur le résultat et « Open the page » : Chrome rouvre l'article |
| 10 | 8 s | Réglages rapides | Descendre les réglages rapides, tap sur la tuile « Screen memory » : elle passe à « Paused » |

## 4. Sous-titres

Chaque sous-titre couvre le plan du même numéro. Version anglaise (vidéo principale) :

1. SeekMind is opened for the first time.
2. A short introduction: SeekMind remembers the text of the screens you see, and everything stays on your phone.
3. Before anything is read, SeekMind shows what it reads, why, and what happens to the data. The whole text is shown.
4. The user can refuse. SeekMind then works in a limited mode and reads nothing.
5. The disclosure can be opened again at any time from the banner. Here the user agrees.
6. The user chooses which kinds of apps to remember. Passwords are never read; banking apps and private browsing are excluded.
7. The user turns on SeekMind's accessibility service in Android's settings. SeekMind never performs actions in other apps.
8. The user reads a web page in another app.
9. Back in SeekMind, a word from that page finds the screen again, and opens it.
10. Remembering can be paused at any time from the quick settings.

Version française (vidéo facultative) :

1. Première ouverture de SeekMind.
2. Une courte présentation : SeekMind mémorise le texte des écrans que vous voyez, et tout reste sur votre téléphone.
3. Avant toute lecture, SeekMind montre ce qu'il lit, pourquoi, et ce que deviennent les données. Le texte est affiché en entier.
4. L'utilisateur peut refuser. SeekMind fonctionne alors en mode limité et ne lit rien.
5. La divulgation se rouvre à tout moment depuis le bandeau. Ici, l'utilisateur accepte.
6. L'utilisateur choisit les familles d'applications à mémoriser. Les mots de passe ne sont jamais lus ; banques et navigation privée sont exclues.
7. L'utilisateur active le service d'accessibilité de SeekMind dans les réglages d'Android. SeekMind n'effectue jamais d'action dans les autres applications.
8. L'utilisateur lit une page web dans une autre application.
9. De retour dans SeekMind, un mot de cette page retrouve l'écran, puis l'ouvre.
10. La mémorisation se met en pause à tout moment depuis les réglages rapides.

## 5. Liste de contrôle

Avant :

- [ ] Téléphone en anglais, installation neuve depuis la piste interne, SeekMind jamais ouvert.
- [ ] Ne pas déranger actif, aucune notification ni donnée personnelle visible, mode démo (facultatif).
- [ ] Chrome sans compte connecté ; article sur le phare d'Ar-Men ouvert une fois dans un onglet normal, puis Chrome laissé en arrière-plan.
- [ ] Liste des services d'accessibilité courte et sans rien de personnel.
- [ ] Tuile « Screen memory » présente dans les réglages rapides.
- [ ] Batterie au-dessus de 50 %, luminosité fixe, rotation bloquée en portrait.

Pendant :

- [ ] Une seule prise, sans coupe, du plan 1 au plan 10.
- [ ] La divulgation défile assez lentement pour être lisible sur une pause de la vidéo.
- [ ] Le refus (« No thanks ») et la réouverture par le bandeau sont visibles.
- [ ] Au plan 8, l'article reste immobile 3 s avant le retour dans SeekMind.
- [ ] La confirmation d'Android à l'activation du service est visible.

Après :

- [ ] Sous-titres ajoutés sans couper la prise ; durée entre 90 s et 3 min.
- [ ] Vidéo mise en ligne en lien **non répertorié** (YouTube ou équivalent), lien vérifié depuis un
      navigateur sans compte.
- [ ] Lien saisi dans la déclaration d'accessibilité de la Play Console (M11-03).
- [ ] Mode démo quitté, Ne pas déranger désactivé.
