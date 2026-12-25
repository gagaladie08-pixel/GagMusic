# GagMusic

Lecteur musical **Android** local, hors ligne d'abord, écrit en Kotlin + Jetpack Compose.
Bibliothèque locale, lecteur plein écran, paroles synchronisées, artistes et albums enrichis,
playlists classiques, et **15 thèmes visuels** (Cyber Nova, Cloud Nine, African Confessions…).

> **Version des sources : `0.7.0` (versionCode 15)** · applicationId `com.gagmusic.app` · Android 8.0+ (minSdk 26, targetSdk 35)

---

## État réel du projet

| | |
|---|---|
| **Code** | 93 fichiers Kotlin, ~7 520 lignes (hors tests) |
| **Tests** | 22 fichiers de tests unitaires (JVM/Robolectric), 8 fichiers de tests instrumentés (émulateur) |
| **Vérification de sources** | `python3 scripts/verify-project.py` → **OK** (15 palettes / 120 jetons exacts, 25 familles de polices licenciées, manifeste sans localisation) |
| **Compilation** | Via **GitHub Actions** — aucun JDK ni SDK Android n'est nécessaire pour lire ou modifier les sources |
| **APK** | **0.5.0 (debug)** — voir [Télécharger l'APK](#télécharger-lapk-de-test) ; l'APK 0.5.0 est produit par la CI de la branche, la release publique porte encore 0.4.0 |

⚠️ **Changement d'identité.** `com.gagmusic.app` est une **nouvelle** application pour Android : elle
s'installe à côté de l'ancienne, ne partage ni ses données ni son certificat, et ne peut pas recevoir
les mises à jour de celle-ci. C'est volontaire — l'ancienne clé de signature a été perdue, donc une
nouvelle identité repart proprement (voir [skill 08](./skills/08-build-signing-release.md)).

---

## Télécharger l'APK de test

**[GagMusic 0.5.0 — APK debug (89,8 Mo)](https://github.com/gagaladie08-pixel/GagMusic/actions/runs/47694538537)**

Compilé et vérifié par [l'exécution 47694538537](https://github.com/gagaladie08-pixel/GagMusic/actions/runs/47694538537) :
build, lint, **288 tests JVM** et APK de test tous verts.

| | |
|---|---|
| Fichier | `GagMusic-0.5.0-debug.apk` |
| Taille | 89 821 392 octets |
| SHA-256 | `2a865647e8cac364aaa326cccf77ea0ac787dfd55f88820e339965eeae3a76ae` |
| Package | `com.gagmusic.app` (vérifié dans le manifeste compilé) |
| Signature | clé **debug éphémère** — APK de test, pas une release de production |

**Où le prendre :** onglet **Actions** → [exécution 47694538537](https://github.com/gagaladie08-pixel/GagMusic/actions/runs/47694538537)
→ section **Artifacts** → `GagMusic-0.5.0-debug`. Le zip contient l'APK et `SHA256SUMS.txt` ; vérifier avec
`sha256sum -c SHA256SUMS.txt`.

⚠️ **Signature de test.** L'APK est signé avec une clé debug **éphémère** générée par le runner : elle change
à chaque build. Deux APK de test successifs ne s'installent donc pas forcément l'un sur l'autre. Le manifeste
compilé a été inspecté : `com.gagmusic.app` présent, **aucune** trace de l'ancienne identité, Internet et
permissions audio seulement, **micro et caméra seulement pour le message du Gag Wrapped, aucune localisation**.

---

## Ce qui marche aujourd'hui

### Lecture
- Scan de la musique locale via **MediaStore** (permission demandée seulement quand elle sert).
- **Lecteur plein écran** : pochette ↔ paroles, commandes protégées par les insets système **+ 20 dp**,
  mini-player persistant, **file d'attente** pleine hauteur (retour au morceau courant, retrait avec
  *Annuler*, monter/descendre, titres déjà joués atténués).
- Lecture via **Media3 / ExoPlayer** dans un `MediaSessionService` : focus audio, casque débranché,
  interruptions, commandes Bluetooth et écran verrouillé.
- Reprise de la **position** après fermeture ; depuis la pochette, lecteur *gauche → VO / droite → VF sauvegardée* (une VF absente propose de la créer),
  bibliothèque *gauche → Lire ensuite / droite → Informations*.
- **Répétition / aléatoire** : un seul bouton qui cycle OFF → TOUT → ALÉATOIRE → UN TITRE → N FOIS
  (N = 2, 3, 5 ou 10, choisi par appui long), persisté entre deux lancements ; l'aléatoire utilise le
  vrai `shuffleModeEnabled`, l'ordre d'origine est conservé.
- Historique local fondé sur des **écoutes réellement validées** (une minute jouée), pas sur des ouvertures.

### Paroles
- **LRC, Enhanced LRC, TTML / LiriQo** : les temps natifs par mot sont conservés, jamais inventés.
- Paroles, source et horodatage **sauvegardés ensemble dans SQLite** : retrouvés à la réouverture, **hors ligne**.
- **Fenêtre de 3 lignes** dans le lecteur : la ligne chantée au centre, la précédente et la suivante
  à 45 % d'opacité ; les lignes vides sont sautées. Le titre n'apparaît qu'**une fois** en mode immersif.
- Ligne active centrée, y compris aux extrémités ; choix VO/VF prioritaire.
- Recherche en ligne **volontaire** pour le morceau réellement écouté, jamais sur toute la collection.
- **Traduction des paroles** via ML Kit sur l’appareil : packs gérés uniquement dans Réglages, langues source ML Kit vers le français, détection multilingue ligne par ligne. VO et horodatages conservés ; VF sauvegardée séparément après confirmation. Les diagnostics éventuels de ML Kit sont distincts du texte traduit.

### Artistes, albums, catalogue
- Artistes et collaborations séparés avec prudence (`feat.`, champs multi-valeurs, homonymes distingués par MBID).
  Les cas ambigus restent corrigeables à la main, sans identité inventée.
- Biographies FR et portraits **du morceau réellement joué**, sur autorisation explicite ; identité vérifiée
  MusicBrainz → Wikidata → article, licence vérifiée, attribution conservée.
- Cascade de sources qui **dit pourquoi elle saute** (pas de clé, pas de réseau, quota, 404) — jamais d'échec silencieux.
- Albums : fusion des éditions, édition représentative, classification locale Albums / EP / Mixtapes.
- Tris par nombre de titres dans les deux sens ; morceaux masqués sans toucher aux fichiers.

### Playlists
- Playlists **classiques** (création, ajout, réordonnancement, suppression avec annulation).
- **17 modèles intelligents** : les concepts sont conservés dans la conception, **pas encore générés** par
  cette version (l'app le dit explicitement, aucune liste simulée).

### Thèmes
- **15 palettes** reprises de NovaStat (Cyber Nova par défaut), plus un thème personnalisé.
- Chaque thème définit 8 couleurs, 2 polices et un style d'icônes ; **aucune couleur en dur** dans les écrans.
- Changement de thème appliqué instantanément, clair comme sombre.

### Réseau et confidentialité
- Clés API dans un **coffre chiffré** (AES-GCM + Android Keystore), saisie masquée, suppression individuelle.
- Aucun secret embarqué dans le code ou dans les logs.
- Manifeste : Internet autorisé **explicitement** pour les requêtes volontaires ; **pas de microphone, pas de localisation**.
- Fichiers audio **jamais modifiés** : les enrichissements vivent en base, pas dans les tags.
- Sauvegardes automatiques Android désactivées.

---

## Ce qui n'est pas encore là

Dit franchement, pour éviter les attentes fausses :

| Fonction | État |
|---|---|
| Playlists intelligentes (17 modèles) | Concepts écrits, **non générés** |
| Onglet **Listening Party** | Accueil Créer / Rejoindre, mot de passe de session facultatif, salle d'attente, puis écran de session (pochette, paroles, commandes pour l'hôte seulement, 5 personnes max). Le son passe par un relais (`server/`), avec ~4 s de décalage. Messages écrits entre membres. **Non éprouvé sur téléphone** ; pas encore de voix |
| Onglet **Stats** (Nova) | Statistiques, classements, certifications et Panthéon calculés par Nova à partir des écoutes de GagMusic, sans détection par les notifications. Voir `docs/conception/23-nova-stats.md`. **Non éprouvé sur téléphone** |
| Onglet **YouTube** | Écran d'attente, aucun téléchargement |
| Édition des tags dans l'audio | Non intégrée (les fichiers restent intacts) |
| Fusion d'albums par action manuelle | Heuristiques locales seulement |
| Fil Rouge, égaliseur, vitesse de lecture, minuterie d'arrêt | Non intégrés |
| APK de release signé | Aucune clé de release n'existe encore |

---

## Architecture

```
app/src/main/java/com/gagmusic/app/
├── MainActivity.kt          # point d'entrée, edge-to-edge, permissions
├── GagApplication.kt        # initialisation
├── MainViewModel.kt         # état de l'app, StateFlow
├── data/                    # GagDatabase (SQLite), Catalog, MusicRepository, LrcParser…
├── enrichment/              # cascade de sources, RemoteHttp, coffre de clés, ML Kit
├── playback/                # PlaybackService (MediaSessionService), compteur d'écoutes
└── ui/                      # GagApp, screens/, components/, theme/
```

- **UI** : Compose, Material 3, navigation par état (`tab` + `route`), `collectAsStateWithLifecycle`.
- **Données** : SQLite avec migrations additives et **testées**, schéma exporté.
- **Lecture** : Media3 `MediaSessionService` — le player ne vit jamais dans l'Activity.
- **Réseau** : OkHttp avec timeouts, cache en base, **2 requêtes simultanées** au maximum.

---

## Construire

### Via GitHub Actions (recommandé, aucune installation locale)

| Workflow | Ce qu'il fait | Déclencheur |
|---|---|---|
| [`gagmusic-source-checks.yml`](.github/workflows/gagmusic-source-checks.yml) | `verify-project.py`, compilation de l'app et des tests, tests JVM, lint — **sans APK** | push / PR |
| [`gagmusic-apk.yml`](.github/workflows/gagmusic-apk.yml) | compilation + lint + tests JVM + **APK debug** + artefacts | push / PR / manuel |
| [`gagmusic-device-tests.yml`](.github/workflows/gagmusic-device-tests.yml) | tests instrumentés sur **émulateur API 29** (insets, navigation, persistance) | manuel / modifications de `androidTest/` |

Les tests d'émulateur sont **volontairement séparés** : un émulateur lent ne doit jamais faire croire
que le code ne compile pas, ni bloquer la production d'un APK.

Les APK produits sont des **artefacts de workflow** (onglet *Actions* → exécution → *Artifacts*), pas des
releases GitHub tant qu'une clé de release n'est pas configurée.

### En local

Prérequis : JDK 17 et Android SDK (compileSdk 35).

```bash
./gradlew testDebugUnitTest            # tests unitaires
./gradlew lintDebug                    # lint (abortOnError = true)
./gradlew assembleDebug                # APK debug
./gradlew connectedDebugAndroidTest    # tests instrumentés (émulateur ou appareil)
python3 scripts/verify-project.py      # garde-fous du dépôt
```

### Signature de release (à faire une seule fois, pour de vrai)

Aucune clé de release n'existe. Avant le premier APK de release : créer le keystore **une fois**, le
sauvegarder **hors du dépôt**, puis publier l'empreinte SHA-256 du certificat dans ce README.
Procédure complète : [skill 08 — Build, signature et livraison](./skills/08-build-signing-release.md).

---

## Skills anti-bug

Le dossier [`skills/`](./skills/) contient **11 fiches de règles** issues des bugs réellement rencontrés
par cette application. Chaque fiche couvre une catégorie de bug : le code faux, le code juste, les règles
numérotées, les tests qui prouvent que c'est réglé, et une checklist.

| # | Fiche | Catégorie |
|---|---|---|
| 01 | [Cycle de vie Android](./skills/01-android-lifecycle.md) | État perdu, rotation, processus tué |
| 02 | [Lecture Media3](./skills/02-media3-playback.md) | Player bloqué, focus audio, service tué |
| 03 | [Persistance SQLite](./skills/03-persistence-sqlite.md) | Données perdues, migrations cassées |
| 04 | [UI Compose](./skills/04-compose-ui-layout.md) | **Commandes coupées**, insets, recomposition |
| 05 | [Réseau et API](./skills/05-network-api-resilience.md) | Timeouts, quotas, clés absentes |
| 06 | [Permissions et stockage](./skills/06-permissions-scoped-storage.md) | Permission refusée, Android 13/14/15 |
| 07 | [Stratégie de test](./skills/07-testing-strategy.md) | Bug qui revient, test qui ne teste rien |
| 08 | [Build et signature](./skills/08-build-signing-release.md) | **APK non livrable**, clé perdue |
| 09 | [Performance et batterie](./skills/09-performance-battery.md) | Jank, ANR, batterie |
| 10 | [Checklist de revue](./skills/10-code-review-checklist.md) | À passer avant chaque commit |
| 11 | [L'art du code en 2026](./skills/11-lart-du-code-2026.md) | Coder avec l'IA, 20 conseils sourcés |

**Règle d'or :** *un bug n'est corrigé que si un test échoue avant le correctif et passe après.*

---

## Documentation

- [`CAHIER_DES_CHARGES.md`](./CAHIER_DES_CHARGES.md) — cahier des charges v0.11 (conception de référence, en pause).
- [`docs/conception/`](./docs/conception/) — 21 fiches de conception (accueil, player, paroles, artistes, albums, playlists, API, thèmes).
- [`docs/developpement/`](./docs/developpement/) — comptes rendus de développement et de vérification.
- [`docs/references/`](./docs/references/) — références externes utilisées pour la conception.

⚠️ Les documents de `docs/developpement/` parlent d'APK, de certificats et de clés qui appartiennent à
**l'ancienne identité** (applicationId historique, variante `.next` supprimée). Ils sont conservés comme
historique et ne décrivent pas l'état de `0.4.0`.

---

## Licence et crédits

- Code : projet personnel de l'auteur du dépôt.
- Thèmes : palettes de **NovaStat** (projet du même auteur).
- Polices : 25 familles sous licences libres, notices et licences incluses dans
  [`app/src/main/assets/font-licenses/`](./app/src/main/assets/font-licenses/).
- Dépendances : Jetpack Compose, Media3, OkHttp, Coil, ML Kit Translate — licences dans
  [`app/src/main/assets/third-party/`](./app/src/main/assets/third-party/).
- Aucun code de **Namida** n'est utilisé (son EULA interdit le rebrand et la redistribution).
