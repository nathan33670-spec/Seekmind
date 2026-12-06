# ADR-0013 — Modèle embarqué français et anglais

| | |
|---|---|
| **Statut** | Accepté — décision du porteur du projet (3 décembre 2026, ticket M10-07) |
| **Date** | 2026-12-03 |
| **Modifie** | [ADR-0010](0010-modele-francais-et-packs-de-langue.md) §1 : le modèle de l'identifiant `fr` |

## Contexte

L'ADR-0010 embarque `antoinelouis/french-me5-small` : `multilingual-e5-small` dont le vocabulaire a été
réduit aux jetons d'un corpus de presse française (37 200 jetons, ~36 Mo). Un texte anglais y est découpé en
fragments de mots, et sa recherche par le sens se dégrade ; or l'anglais est la langue la plus présente sur
un téléphone français après le français (interfaces, sites, messages).

L'étude M10-07 ([mesures du 3 décembre 2026](../mesures/2026-12-03-etude-M10-07.md)) a refait la même
réduction, sur le même modèle, avec les corpus de presse française **et** anglaise : 39 938 jetons, 37,6 Mo
(+1 Mo). Sur `testdata/eval`, Rappel@5 0,863 contre 0,838 pour `fr` (autant que `multi`), toutes les
requêtes bilingues retrouvées (1,000 contre 0,900), 98 % des phrases anglaises découpées comme `multi`
(17 % pour `fr`). Le porteur a choisi le 3 décembre 2026 : « Remplacer fr par fr-en ».

## Décision

1. Le modèle embarqué est `intfloat/multilingual-e5-small` (révision `614241f622f53c4eeff9890bdc4f31cfecc418b3`,
   poids `model.safetensors`), **réduit à 39 938 jetons** : ceux qu'utilisent les 290 000 premières phrases
   des corpus Leipzig `fra_news_2020_300K` et `eng_news_2020_300K`, tokenisées comme passages et comme
   requêtes, plus les jetons spéciaux et ajoutés, dans leur ordre d'origine. Les couches ne changent pas.
2. La réduction est faite par l'outillage du dépôt (`tools/model/prune_vocab.py`, appelé par
   `build_model.py`) : poids, tokenizer et archives des corpus sont épinglés par leur SHA-256 ; le résultat
   est vérifié contre `model.lock.json` comme avant.
3. Il garde l'identifiant de catalogue **`fr`** : le réglage enregistré et le chemin des assets
   (`model/fr`) ne changent pas. Ses langues deviennent français et anglais ; il prend le **`modelId` 3**.
   Au premier lancement après la mise à jour, à la création du catalogue, l'écart entre `meta.model_id` et le
   `modelId` du modèle actif vide les vecteurs et planifie leur recalcul (mécanisme du ticket M4-06, comme une
   activation). La recherche par le sens n'utilise jamais des vecteurs d'un autre modèle : tant que
   `meta.model_id` diffère du modèle actif, elle est indisponible et la recherche par mots-clés reste seule.
4. Le pack multilingue est proposé à la fin de l'accueil quand aucune langue du téléphone n'est le français
   **ni l'anglais** (embeddings §5.4).

## Conséquences

- +1 Mo à l'installation ; la limite de taille de l'APK n'est pas en jeu.
- Une mise à jour recalcule tous les vecteurs une fois, en tâche de fond, sous les conditions habituelles
  (embeddings §5.3).
- Le pack `multi` ne sert plus qu'aux téléphones réglés dans une autre langue.
- La construction télécharge deux archives de 300 000 phrases (Leipzig) ; une archive modifiée sur le
  serveur arrête la construction (empreinte), comme un poids modifié.

## Alternatives écartées

- **Garder `french-me5-small`** : recherche anglaise et bilingue nettement moins bonne pour 1 Mo d'écart.
- **Nouvel identifiant `fr-en`** : obligerait à migrer le réglage enregistré et le chemin des assets, sans
  rien apporter à l'utilisateur.
- **Packs par langue (es, de, it)** : piste B de l'étude, non retenue pour la v1.
