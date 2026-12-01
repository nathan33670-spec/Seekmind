# Publication sur Google Play

Marche à suivre, pas à pas, de la première mise en ligne (ticket M11-05). Les étapes marquées **[Porteur]**
se font dans la Play Console ou dans les réglages du dépôt : elles demandent le compte du porteur du projet.
Rien de ce qui suit n'entre dans le dépôt, à part les étiquettes de version (INV-10).

## 1. Préparer les secrets et les variables **[Porteur]**

Une seule fois, dans GitHub → *Settings* → *Secrets and variables* → *Actions*
([prérequis §3](../04-prerequis.md#3-clés-et-secrets)) :

| Nom | Genre | Contenu |
|---|---|---|
| `UPLOAD_KEYSTORE_B64` | Secret | Keystore PKCS12 de la clé d'import, encodé en base64 (`base64 -w0 upload.p12`) |
| `UPLOAD_KEYSTORE_PASSWORD` | Secret | Mot de passe du keystore |
| `UPLOAD_KEY_ALIAS` | Secret | Alias de la clé dans le keystore |
| `UPLOAD_KEY_PASSWORD` | Secret | Mot de passe de la clé |
| `ADMOB_APP_ID` | Variable | Identifiant d'application AdMob de production (`ca-app-pub-…~…`) |
| `ADMOB_REWARDED_UNIT_ID` | Variable | Identifiant du bloc d'annonces récompensées (`ca-app-pub-…/…`) |

Le keystore d'import se crée avec `keytool` (RSA 4096, PKCS12). Ses mots de passe vont dans le gestionnaire
de mots de passe du porteur ; le fichier ne reste sur aucun disque partagé.

Les identifiants AdMob ne sont pas des secrets : ils figurent dans l'application publiée. Le lot et l'APK
`release` de la variante `ads` **refusent** les identifiants de test de Google (`:app:verifyAdsReleaseAdMobIds`) : un
oubli fait échouer la construction, jamais une publication avec des annonces de test.

## 2. Construire une version

1. Vérifier que la CI de `main` est verte sur le commit à publier. Le workflow refuse une étiquette posée sur
   un commit qui n'est pas sur `main`.
2. Créer et pousser une étiquette `vX.Y.Z` sur ce commit :

   ```bash
   git tag -a v1.0.0 -m "SeekMind 1.0.0" <commit>
   git push origin v1.0.0
   ```

3. Le workflow `release` se lance. Il produit `versionName` = `X.Y.Z` et `versionCode` = `X×10000 + Y×100 + Z`
   (1.0.0 → 10000). Ce numéro est au-dessus de tous ceux du workflow `bundle`, qui numérotait la piste
   interne avec ses numéros d'exécution ([prérequis §6](../04-prerequis.md#6-intégration-continue)). Play
   exige des numéros strictement croissants : une version déjà téléversée ne se republie pas, on étiquette
   la suivante.
4. Il échoue, sans rien produire, si un secret ou une variable manque, si un garde-fou échoue (manifeste,
   dépendances, graphe de modules, API interdites, alignement 16 Ko, taille du lot), ou si la signature ne
   se vérifie pas.
5. L'artefact `seekmind-X.Y.Z` contient les deux lots signés, `app-ads-release.aab` (publié) et
   `app-offline-release.aab` (repli sans réseau, [bascule](bascule-offline.md)), et leurs fichiers de
   correspondance R8 (`mapping.txt`), à téléverser avec le lot pour lire les traces de plantage de la
   console. Il est conservé 90 jours ; le porteur garde une copie hors de GitHub.

## 3. Play App Signing **[Porteur]**

À la création de l'application dans la Play Console :

1. Accepter Play App Signing : Google conserve la clé de signature de l'application ; le lot est signé par la
   **clé d'import**, que Google vérifie.
2. Téléverser le certificat de la clé d'import si la console le demande (`keytool -export -rfc`).
3. En cas de perte de la clé d'import, la console permet d'en déclarer une nouvelle : la clé de signature
   de l'application, elle, ne change pas.

## 4. Piste de test interne **[Porteur]**

1. Téléverser `app-ads-release.aab` et son `mapping.txt` sur la piste interne.
2. Installer depuis le Play Store sur le téléphone de test (pas par `adb` : la livraison du pack de langue
   passe par Play).
3. Vérifier le **pack de langue** (validation de M4-07) : téléphone sans langue française, Réglages →
   Langues → « Télécharger » ; le pack s'installe, la recherche par le sens fonctionne en anglais.
4. Rejouer le parcours de recette rapide : présentation, activation du service, une capture, une
   recherche, le journal, les réglages, la feuille de crédits et une annonce récompensée.

## 5. Test fermé **[Porteur]**

Le protocole et le recrutement sont dans [test-ferme.md](test-ferme.md). En bref :

1. Créer la piste « Test fermé », y promouvoir la version de la piste interne.
2. Inviter au moins douze testeurs (liste d'adresses ou groupe Google) si le compte est soumis à la règle
   des quatorze jours, avec les profils d'appareils exigés.
3. Laisser tourner **quatorze jours consécutifs** avec au moins douze testeurs inscrits ; recueillir les
   retours du protocole.
4. Corriger, étiqueter une nouvelle version si besoin, la promouvoir sur la même piste.

## 6. Demande d'accès à la production **[Porteur]**

Quand la console le permet, après le test fermé :

1. Remplir le questionnaire d'accès à la production : nombre de testeurs, durée, retours reçus et
   corrections apportées (reprendre le bilan de `test-ferme.md`).
2. Vérifier la [liste de contrôle avant soumission](../05-conformite-play-store.md#10-liste-de-contrôle-avant-soumission)
   et les [déclarations](../05-conformite-play-store.md#5-déclarations-dans-la-play-console) (M11-03).
3. Promouvoir la version en production, en déploiement progressif (par exemple 10 %, puis 50 %, puis 100 %),
   en surveillant les plantages et les avis.

## 7. Après la publication

- Conserver l'artefact de la version publiée (lots et `mapping.txt`) hors de GitHub.
- Une version corrective est une nouvelle étiquette (`v1.0.1`), jamais une reconstruction de la même.
- En cas de refus lié à la publicité ou au réseau : [bascule vers la variante `offline`](bascule-offline.md).
