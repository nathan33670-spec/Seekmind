# Fiche Google Play (M11-01)

Textes et visuels de la fiche de l'application, pour la variante `ads` (publiée) et la variante `offline`
(solution de repli, [bascule-offline.md](bascule-offline.md)). Règles : [conformité §7](../05-conformite-play-store.md#7-fiche-de-lapplication).

## 1. Textes

Les textes sont dans `docs/store/listing/<variante>/<langue>/`, un fichier par rubrique de la Play
Console, à coller tels quels :

| Fichier | Rubrique de la Play Console | Limite |
|---|---|---|
| `title.txt` | Nom de l'application | 30 caractères |
| `short-description.txt` | Description courte | 80 caractères |
| `full-description.txt` | Description complète | 4 000 caractères |
| `release-notes.txt` | Notes de version (première publication) | 500 caractères |

`scripts/check-store-listing.sh docs/store/listing` (étape de la CI `ci`) vérifie que chaque texte existe
et respecte sa limite. Il refuse aussi les termes que la conformité §7 proscrit (« espion »,
« surveillance », « enregistre tout »). Pour la variante `ads`, il refuse en plus toute affirmation d'absence
de réseau : « sans accès à Internet », « zéro réseau », « zéro cloud » et leurs équivalents anglais.

Choix de rédaction :

- **Exclusions décrites telles qu'elles sont** : seuls les écrans de mot de passe sont « jamais mémorisés »
  (règle absolue, [confidentialité §2](../specs/confidentialite.md)). Banques et santé, navigation privée et
  écrans protégés sont « exclus automatiquement » : listes et heuristiques, qu'une règle de l'utilisateur
  peut lever pour une application.
- **« Ne nous envoie »** (variante `ads`) : la fiche Data safety déclare la collecte du SDK publicitaire ;
  la fiche dit que l'éditeur ne reçoit rien, pas que rien ne sort.
- **L'accessibilité dès la première phrase** : ce qui est lu, pourquoi, avec quel accord, et le fait que
  SeekMind n'agit jamais sur l'écran (INV-02).
- **La formule exacte de la conformité** : « Ce que SeekMind mémorise ne quitte jamais votre téléphone ».
- **Le retour à la source** n'est pas promis comme exact : SeekMind « rouvre l'application d'origine, et la
  page web quand son adresse était visible » ([retour à la source](../specs/retour-source.md)).
- **Aucun chiffre de crédits** : les plafonds restent une question ouverte du porteur, et la fiche ne doit
  pas les contredire. La fiche dit « des recherches sont offertes ».
- **La variante `offline`** remplace le paragraphe « Publicité à la demande » par « Sans publicité, sans
  réseau ». Elle mentionne l'import d'un pack de langue depuis un fichier.
- **L'adresse de la politique de confidentialité** est celle du site de GitHub Pages (M11-02) : `confidentialite.html`
  pour la fiche française, `privacy.html` pour la fiche anglaise.

## 2. Captures d'écran

Huit vues, au format téléphone (1080 × 2400), avec des données **fictives** : l'application de test
(`fixtureapp`) et des textes inventés. Aucune donnée personnelle réelle, aucun nom de personne existante,
aucune application tierce reconnaissable. Barre d'état propre (heure 09:41, batterie pleine, aucune
notification), thème clair, pour les deux langues.

| # | Écran | Contenu | Légende (FR / EN) |
|---|---|---|---|
| 1 | Recherche, résultats | Requête « le resto italien vu mardi soir », trois cartes issues de l'application de test | « Décrivez-le, SeekMind le retrouve » / "Describe it, SeekMind finds it" |
| 2 | Recherche, filtres compris | Pastilles « mardi soir » et le nom de l'application de test sous le champ | « Une date, une application : il comprend » / "A date, an app: it understands" |
| 3 | Détail d'une capture | Texte complet, termes surlignés, bouton de retour à la source | « Retrouvez le texte et sa source » / "Get the text back, and its source" |
| 4 | Divulgation | Premier écran de la divulgation, en entier | « Rien n'est lu sans votre accord » / "Nothing is read without your consent" |
| 5 | Familles d'applications | Les quatre familles, « réseaux sociaux » décochée | « Vous choisissez ce qui est mémorisé » / "You choose what is remembered" |
| 6 | Journal | Une journée de captures fictives, menu « Supprimer » ouvert | « Tout est visible, tout s'efface » / "See everything, erase anything" |
| 7 | Réglages › Mémorisation | Ligne « Mettre en pause » et tuile des réglages rapides | « Une pause en un geste » / "Pause in one gesture" |
| 8 | Feuille de crédits (`ads`) ou Réglages › Activation (`offline`) | Bouton « Regarder une publicité » ou champ du code d'activation | « Publicité seulement à votre demande » / "Ads only when you ask" |

**Image de présentation** (1024 × 500) : le logo, le nom et la phrase « Votre mémoire d'écran, sur votre
téléphone » / "Your screen memory, on your phone", sur le fond de la couleur principale du thème. Aucune
capture d'écran incrustée, aucune promesse chiffrée.

Les captures sont faites sur le téléphone de test pendant la recette (M11-06), avec la variante soumise.
Elles ne sont pas versionnées dans ce dépôt.

## 3. Notes de version

Première publication : `release-notes.txt`. Pour les versions suivantes, deux ou trois phrases sur ce qui
change pour l'utilisateur, jamais de détail technique, et la même vérification de longueur (500 caractères).
