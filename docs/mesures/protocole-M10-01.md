# Protocole — campagne batterie et thermique (M10-01)

Ce protocole décrit la campagne de 24 heures du ticket [M10-01](../plan/M10-durcissement.md#m10-01--campagne-batterie-et-thermique).
Il est exécuté par le porteur du projet sur le téléphone de test, deux fois : mémorisation active, puis
mémorisation en pause. La différence entre les deux donne la consommation attribuable. Les résultats vont
dans `docs/mesures/AAAA-MM-JJ-campagne-M10-01.md`, selon la grille du §6.

## 1. Cibles

| Exigence | Cible | Où on la lit |
|---|---|---|
| ENF-BAT-01 | ≤ 3 % de batterie par jour, attribuables, pour 4 h d'écran | `batterystats`, différence des deux passages (§5.1) |
| ENF-BAT-02 | Aucun travail écran éteint, hors lots d'embeddings planifiés | `batterystats` (temps de calcul écran éteint) et compteurs de réveils (§5.2) |
| ENF-MEM-01 | ≤ 80 Mo PSS, service seul | `dumpsys meminfo` au repos (§4.3) |
| ENF-MEM-02 | ≤ 400 Mo PSS pendant les embeddings | `dumpsys meminfo` pendant un lot (§4.3), repris par M10-02 |
| ENF-STO-01 | ≤ 1,5 Mo par jour | taille de la base avant et après (§4.4) |

## 2. Préparation

1. **Build** : le build `benchmark` de la variante `ads`. C'est le build `release` (réduit par R8, non
   débogable), mais signé avec la clé de debug : l'APK `release` n'est signé que par le workflow de
   publication, et `adb install` refuse un APK non signé. Le build `debug` n'est pas optimisé et ne
   convient pas à la mesure.

   ```bash
   ./gradlew -Pseekmind.admob.allowTestIds=true :app:assembleAdsBenchmark
   adb install -r app/build/outputs/apk/ads/benchmark/app-ads-benchmark.apk
   ```

   Sans les identifiants AdMob de production, les annonces sont celles de test de Google, ce qui ne
   change pas la mesure. Le build `benchmark` inclut aussi l'ABI `x86_64` des émulateurs, ce qui
   grossit l'APK sans changer ce qui tourne sur le téléphone.
2. **Téléphone** : chargé à 100 %, puis débranché. Wi-Fi actif, données mobiles comme d'habitude,
   luminosité automatique. Aucune autre installation pendant la campagne.
3. **SeekMind** : accueil terminé, familles d'applications choisies, consentement donné, mémorisation
   active. Les compteurs du diagnostic partent de zéro le jour de la campagne : commencer après minuit, ou
   noter les compteurs de départ (Réglages → Diagnostic → Partager).
4. **Variables** (sur l'ordinateur) :

   ```bash
   APP=fr.corsicajack.seekmind
   adb shell dumpsys package $APP | grep userId=   # noter l'uid, pour lire batterystats
   ```

## 3. Scénario de 24 heures

Usage type, réparti sur la journée : **4 h d'écran allumé** au total.

| Bloc | Durée d'écran | Contenu |
|---|---|---|
| Matin | 1 h | Messagerie, actualités dans le navigateur, courriel |
| Midi | 30 min | Réseaux sociaux, vidéo courte (une application de vidéo) |
| Après-midi | 1 h 30 | Navigateur (plusieurs sites), documents, notes, une application de banque (exclue d'office) |
| Soir | 1 h | Messagerie, lecture longue, une recherche dans SeekMind toutes les 15 min |

Entre les blocs, écran éteint, téléphone posé. La nuit : téléphone débranché, écran éteint. Dans la
variante `ads`, **aucune demande de publicité** pendant la campagne : la feuille de crédits reste fermée.
Le §5.3 vérifie qu'alors le SDK ne consomme rien.

## 4. Relevés

### 4.1 Début

```bash
adb shell dumpsys batterystats --reset
adb shell dumpsys batterystats --enable full-wake-history
```

Noter la taille de la base affichée dans Réglages → Données (§4.4).

### 4.2 Fin (24 h plus tard)

```bash
adb shell dumpsys batterystats --charged $APP > batterystats-$APP.txt
adb shell dumpsys batterystats --checkin > batterystats-checkin.txt
adb shell dumpsys jobscheduler | grep -A12 "$APP" > jobs.txt
adb shell dumpsys alarm | grep -B2 -A6 "$APP" > alarms.txt
adb shell dumpsys thermalservice > thermal.txt
```

Puis, sur le téléphone : Réglages → Diagnostic → **Partager le diagnostic**, et joindre le texte au rapport.
Il ne contient que des noms de compteurs et des nombres.

### 4.3 Mémoire

```bash
adb shell dumpsys meminfo $APP | grep -E "TOTAL PSS|TOTAL:"   # au repos, après 10 min de capture
```

Pour le pic des embeddings, brancher le téléphone (le lot de charge démarre), puis relever toutes les
5 secondes pendant 2 minutes et garder le maximum :

```bash
for i in $(seq 24); do adb shell dumpsys meminfo $APP | grep "TOTAL PSS"; sleep 5; done
```

Noter aussi tout arrêt du processus par le système :
`adb logcat -b events -d | grep -E "am_kill|am_proc_died" | grep $APP`.

### 4.4 Stockage

La taille de la base affichée dans Réglages → Données, au début et à la fin : le build `release` n'est pas
débogable, ses fichiers ne se lisent pas par `adb`. La différence sur 24 h est comparée à ENF-STO-01.

## 5. Lecture des résultats

### 5.1 Consommation attribuable

Dans `batterystats-$APP.txt`, la ligne `Estimated power use` de l'uid de SeekMind, puis le temps de calcul
(`Total cpu time`, `u=` utilisateur et `s=` système). La consommation attribuable est la différence entre
le passage « mémorisation active » et le passage « en pause », rapportée à la capacité de la batterie.

### 5.2 Répartition par poste (diagnostic local)

Le texte partagé du diagnostic donne, pour la journée, des durées cumulées en millisecondes (temps
écoulé, pas seulement le temps de calcul du processeur ; c'est un majorant de ce dernier) :

| Compteur | Poste |
|---|---|
| `work_tree_ms`, `work_tree_runs` | Lecture de l'arbre d'accessibilité (étape 4 de la capture) |
| `work_probe_ms`, `work_probe_runs` | Sonde de fenêtre sécurisée (étape 6 sans l'OCR) |
| `work_ocr_ms`, `work_ocr_runs` | Reconnaissance de texte (OCR) |
| `work_embedding_ms`, `work_embedding_chunks` | Lots d'embeddings (recherche par le sens) |
| `wake_embedding`, `wake_maintenance` | Réveils du processus par les travaux planifiés de SeekMind |
| `wake_other_work` | Réveils par les travaux planifiés d'une bibliothèque (§5.3) |
| `capture_stored`, `capture_dropped_<motif>` | Issues des captures |

`work_probe_ms` mesure surtout de l'**attente** : la durée de l'étape 6, OCR exclu, comprend l'intervalle
que le système impose entre deux captures d'écran, et la seconde demande de la sonde quand la première
expire. Une valeur élevée ne désigne donc pas un calcul coûteux ; on la rapporte à `work_probe_runs`, et
le coût réel de la sonde se lit dans le temps de calcul total de `batterystats`.

Chaque capture écrit ses compteurs en une seule transaction (et son issue dans une autre) : le diagnostic
ne pèse presque rien dans la mesure.

On compare la part de chaque poste au temps de calcul total de `batterystats`. Le poste le plus coûteux
est celui que le point 4 du ticket corrige en premier (`CaptureConfig`, `OcrConfig`, `IndexConfig`).

**ENF-BAT-02.** Écran éteint, seuls les lots d'embeddings doivent travailler. Il faut vérifier trois
choses :

- dans `batterystats`, le temps de calcul écran éteint de l'uid se limite à ses tâches planifiées
  (`Jobs` de l'uid, toutes servies par `SystemJobService` de WorkManager) ;
- `wake_embedding` reste près de 96 au plus par jour (une période de 15 min) ;
- aucune alarme de SeekMind dans `alarms.txt`.

### 5.3 SDK publicitaire (variante `ads`)

Sans demande de publicité, le SDK ne doit rien consommer :

- `wake_other_work` vaut 0. Un travail planifié par une bibliothèque passe par WorkManager, qui le compte
  dans `wake_other_work`. Ce compteur couvre donc le SDK publicitaire ;
- `alarms.txt` ne contient aucune alarme, et `jobs.txt` aucun service de tâche autre que
  `SystemJobService` de WorkManager ;
- dans `batterystats`, l'uid n'a aucun trafic réseau (`Mobile network`, `Wi-Fi network` : 0 octet) ;
- aucun processus `:ads` ou autre dans `adb shell ps -A | grep $APP`.

Refaire ensuite un court passage d'une heure avec **une** demande de publicité au début, et relever les
mêmes compteurs. Ce que le SDK fait après l'annonce (travaux, réveils, trafic) est noté au rapport.
M10-02 s'en sert pour décider d'isoler le SDK dans un processus dédié.

## 6. Grille du rapport

| | Mémorisation active | En pause | Différence |
|---|---|---|---|
| Durée, écran allumé | | | |
| Batterie consommée (%) | | | |
| Consommation estimée de l'uid (mAh) | | | |
| Temps de calcul de l'uid (s), dont écran éteint | | | |
| `work_tree_ms` / `work_tree_runs` | | — | |
| `work_probe_ms` / `work_probe_runs` | | — | |
| `work_ocr_ms` / `work_ocr_runs` | | — | |
| `work_embedding_ms` / `work_embedding_chunks` | | — | |
| `wake_embedding` / `wake_maintenance` / `wake_other_work` | | | |
| PSS au repos / pic des embeddings (Mo) | | | |
| Arrêts du processus par le système | | | |
| Croissance de la base (Mo) | | | |
| Température maximale relevée (`thermal.txt`) | | | |

Le rapport indique pour chaque cible du §1 si elle est tenue. Sinon, il précise l'écart et la mesure
corrective retenue. Il est fait pour le téléphone de test, puis pour l'émulateur à mémoire réduite
(mémoire seulement : 2 Go de RAM, `-memory 2048`).
