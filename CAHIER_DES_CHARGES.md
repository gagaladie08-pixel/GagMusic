# GagMusic — Cahier des charges

> **Version :** 0.11 (brouillon à valider)
> **Date :** 27 novembre 2026
> **Statut :** conception en cours — §0 à trancher (GagMusic existe déjà) ; **§5.8 Player tranché** (8 décisions §5.8.9) ; **file d'attente = Namida** (§5.8.6) ; **Artistes = Namida + Top 10 GagMusic** (§5.3)
> **Plateforme :** Android (APK)
> **Origine :** projet original, inspiré par Namida (fonctionnalités), avec les thèmes personnels de NovaStat. Aucun code Namida n'est copié.
> **Navigation :** 7 onglets uniquement (voir §5). Accueil, Bibliothèque et Player/Mini-player spécifiés.

---

## 0. Décision de continuité — GagMusic existe déjà

> **Statut : décision à prendre ensemble.** Cette section a été ajoutée le 27 nov. 2026 après inspection du repo `Nova-Rush`.

### 0.1 Ce qui a été trouvé

Le repo `gagaladie08-pixel/Nova-Rush` (public) contient, sur sa branche `main`, **uniquement** `Conception_Nova_Rush.docx` (un ancien document de jeu de rythme). Mais ses **branches** contiennent une application complète :

| Élément | Détail |
|---|---|
| **Nom** | GagMusic |
| **Package** | `com.gagmusic.app` |
| **Technologie** | Android natif — **Kotlin + Jetpack Compose** (pas Flutter) |
| **Branches** | `GagMusic-v0.2.0`, `v0.2.1`, `v0.2.2`, `v0.2.3`, `GagMusic-next-v0.3.0` |
| **Versions livrées** | APK 0.1.0, 0.2.0, 0.2.1, 0.2.2, **0.2.3 (APK de test, 89,6 Mo, publié)** |
| **0.3.0** | Sources présentes, **pas d'APK** (clé de signature perdue, voir §0.4) |
| **Compatibilité** | Android 8.0 minimum (API 26), cible Android 15 (API 35) |
| **Tests** | 145 tests unitaires + 30 tests Android sur 3 configurations (0.2.3) ; 240 tests JVM (0.3.0) |

### 0.2 Correspondance avec GagMusic — c'est le même projet

| Point | GagMusic (déjà fait) | GagMusic (cahier des charges) | Verdict |
|---|---|---|---|
| **Les 7 onglets** | Accueil, Bibliothèque, Artistes, Albums, Playlists, Listening Party, YouTube | Identiques | ✅ **pareil** |
| **Les 15 thèmes** | `ThemeCatalog.kt` : cyber, disco, villain, queen, y2k, velvet, venom, cloud, solara, chaos, survivor, rainbow, revolution, african, angel | Mêmes 15 thèmes NovaStat | ✅ **pareil** (mêmes hex) |
| **Player / mini-player** | `PlayerScreen.kt`, `PlayerTransport.kt`, `PlayerPresentation.kt` + fiche de conception `03-player-et-mini-player.md` | Spécifié §5.8 | ✅ **pareil** |
| **Bibliothèque** | `LibraryScreens.kt`, MediaStore, recherche sans accents, 6 tris | Spécifié §5.2 | ✅ **pareil** |
| **Accueil** | `HomeScreen.kt` + fiche `01-accueil.md` | Spécifié §5.1 | ✅ **pareil** |
| **Paroles** | Karaoké, LRC/TTML, traduction ML Kit, stockage SQLite | V1 chez GagMusic | ✅ GagMusic va plus loin |
| **Artistes / Albums** | Enrichissement auto, biographies, portraits, familles d'albums | À spécifier chez GagMusic | ✅ GagMusic va plus loin |
| **Technologie** | Kotlin natif (comme NovaStat) | Flutter *recommandé* | ⚠️ **différent** |

**Conclusion :** GagMusic couvre déjà tout ce que décrit ce cahier des charges, et bien plus (paroles karaoké, traduction hors ligne, enrichissement des artistes, signatures APK). **Repartir de zéro en Flutter n'a plus de sens** : ce serait refaire en plusieurs mois ce qui existe déjà, testé et installable.

### 0.3 Trois options pour la suite

| Option | Description | Avantages | Inconvénients |
|---|---|---|---|
| **A — Continuer GagMusic** | Reprendre la branche `GagMusic-next-v0.3.0` et avancer : nouveaux onglets, corrections, APK 0.3.0 | Code déjà testé, Android natif, thèmes en place, zéro travail perdu | Le nom reste GagMusic ; il faut d'abord résoudre la clé de signature (§0.4) |
| **B — Renommer GagMusic en GagMusic** | Forker la branche, changer nom/package/icône, republier sous le nom GagMusic | On garde tout le travail ET le nom voulu ; **résout aussi le blocage de signature** (§0.4) | Renommage = nouveau package `com.gagmusic.app` → **nouvelle app** (les données de GagMusic ne migrent pas seules) ; il faudra désinstaller l'ancienne version |
| **C — Repartir en Flutter** | Garder le cahier des charges GagMusic et coder une app Flutter neuve | Multiplateforme, indépendance | **Refaire 6+ mois de travail déjà fait** ; abandonne 240 tests ; risque de régresser sur les paroles/artistes |

**Ma recommandation : Option A ou B.** Le travail de GagMusic est de qualité (tests, docs de conception détaillées, APK publié). Repartir de zéro serait une perte sèche. Le choix A vs B dépend de la question « est-ce que le nom GagMusic est important pour toi, ou est-ce que GagMusic est le vrai nom du projet ? ».

### 0.4 Blocage connu : la clé de signature

D'après le README de GagMusic :

- L'APK 0.2.3 a été signé avec une **clé debug générée sur le runner GitHub Actions**.
- **Cette clé privée n'a pas été retrouvée** lors de l'audit.
- La CI **bloque** désormais toute compilation d'APK qui ne fournirait pas cette clé et le même certificat.
- Conséquence : **aucun nouvel APK 0.3.0 n'est livrable** tant que ce blocage n'est pas levé.

Options pour débloquer :

1. **Retrouver le keystore** (recherche dans les artefacts/backups/secrets GitHub — le workflow `GagMusic-next-device-check.yml` et la doc `09-continuite-signature.md` décrivent la procédure).
2. **Assumer une nouvelle signature** : publier GagMusic/la 0.3.0 sous une **nouvelle identité** (nouveau package), en documentant qu'il faut désinstaller l'ancienne version — ce qui est exactement ce que fait un renommage en GagMusic.
3. **Garder l'ancien APK 0.2.3** comme référence « historique » et livrer la suite sous le nouveau nom.

L'option 2 rejoint l'option B ci-dessus : **renommer en GagMusic résout à la fois le problème de nom et le problème de signature**, puisqu'une nouvelle app avec un nouveau package n'a pas besoin de la clé perdue.

### 0.5 Ce que devient ce cahier des charges

- Si tu choisis **A** : ce document devient une **spécification de référence / backlog** pour GagMusic (les fiches `docs/conception/*.md` sont déjà plus détaillées sur certains points — il faudra les fusionner plutôt que dupliquer).
- Si tu choisis **B** : ce document reste valable, mais il faut ajouter une fiche « Renommage » (package, icône, nom affiché, migration des données, Play Store éventuel).
- Si tu choisis **C** : on continue comme prévu, mais en sachant qu'on refait ce qui existe.

**➡️ Décision attendue de ta part avant de continuer à écrire des specs.**

---

## 1. Vision

**En une phrase :** GagMusic est un lecteur musical Android original, avec une bibliothèque locale riche et une identité visuelle propre (les thèmes Nova), inspiré des idées qui font la force de Namida sans en copier le code.

**Promesse :**
- Écouter sa musique locale simplement, avec une belle interface personnalisable.
- Retrouver les réflexes d'un grand lecteur (bibliothèque, playlists, file d'attente, statistiques) dans une app légère et à soi.
- Garder le contrôle total : code 100 % original, aucune dépendance à la licence restrictive de Namida.

---

## 2. Principes non négociables

| Principe | Détail |
|---|---|
| **Code original** | GagMusic est écrit from scratch. On s'inspire des *idées* et *fonctionnalités* de Namida, jamais de son code, de ses assets, de son nom ou de son icône. |
| **Licence** | Namida est sous EULA restrictif (pas de rebrand, pas de redistribution, pas de commercial sans autorisation). GagMusic ne reprend donc **rien** de Namida tel quel. |
| **Thèmes personnels** | Les couleurs proviennent de NovaStat (projet de l'auteur). Ce sont de simples palettes hex, réutilisables librement dans GagMusic. |
| **Local d'abord** | Pas de compte obligatoire. Musique, playlists et réglages restent sur l'appareil (sauf fonctionnalités en ligne validées plus tard). |
| **Français d'abord** | Langue initiale : français. |

---

## 3. Plateforme et public

- **Plateforme visée :** Android uniquement (APK de test, puis publication éventuelle).
- **Orientation :** portrait (lecteur musical mobile).
- **Public :** l'auteur et ses utilisateurs, amateurs de lecteurs riches type Namida.
- **Hors plateforme (pour l'instant) :** iOS, Windows, Linux, macOS, Web — à reconsidérer uniquement si le choix technique (Flutter) le permet sans surcoût.

---

## 4. Fonctionnalités

> ⚠️ **Point à valider ensemble :** tu as indiqué qu'on parlerait des fonctionnalités en détail. La liste ci-dessous est une **proposition** inspirée de Namida, découpée en MVP / V1 / plus tard. Rien n'est figé.

### 4.1 MVP — V0.1 (premier lecteur fonctionnel)

Objectif : un lecteur local qui marche bien, avec l'identité GagMusic.

- **Bibliothèque locale :** scan des fichiers audio de l'appareil (permission `READ_MEDIA_AUDIO` / stockage), lecture des tags (titre, artiste, album, pochette).
- **Lecture :** lecture / pause, piste suivante / précédente, barre de progression (seek), volume, modes aléatoire et répétition.
- **7 onglets de base :** Accueil, Bibliothèque, Artiste, Album, Playlist, Listening Party, YouTube (voir §5). Les Paramètres s'ouvrent via l'icône ⚙️ de l'Accueil (pas un onglet).
- **File d'attente (queue) :** ajouter, retirer, réordonner ; lecture persistante.
- **Playlists :** créer, renommer, ajouter/retirer des titres, supprimer.
- **Favoris :** marquer des titres comme favoris.
- **Thèmes Nova :** les 15 thèmes de NovaStat (voir §6), sélecteur dans les Paramètres, thème par défaut **Cyber Nova**, choix sauvegardé.
- **Notifications :** notification de lecture avec contrôles (lecture/pause, suivant/précédent).
- **Widget minimal (optionnel MVP) :** contrôles rapides sur l'écran d'accueil Android.

### 4.2 V1 — enrichissement

- **Paroles :** affichage des paroles (fichier `.lrc` local, puis récupération en ligne si validé).
- **Statistiques :** nombre d'écoutes, titres les plus joués, temps d'écoute.
- **Personnalisation avancée :** égaliseur simple, vitesse de lecture, fondu (crossfade), taille des pochettes.
- **Tri et filtres :** tri par titre/artiste/album/date, filtres par genre.
- **Import/export :** playlists au format M3U, sauvegarde/restauration des données.
- **Mode sombre/clair automatique** selon le thème choisi (certains thèmes Nova sont clairs, d'autres sombres).

### 4.3 Plus tard / à discuter en détail

Ces idées viennent de Namida. Chacune demande une discussion (complexité, légalité, temps) :

- **YouTube :** onglet dédié (7ᵉ onglet de la navigation) — recherche et lecture de musique/vidéos YouTube. *(Complexe : extraction audio, conditions d'utilisation de YouTube, téléchargements — voir §5.2.)*
- **Radio & streaming :** écoute de flux radio (URLs de flux), favoris radio.
- **Paroles synchronisées :** paroles synchronisées mot à mot, éditeur de synchronisation.
- **Multi-bibliothèques :** Subsonic, Jellyfin, WebDAV, SMB.
- **Synchronisation entre appareils** sur le réseau local.
- **Android Auto / Wear OS.**
- **Effets audio avancés :** réverb, 8D, suppression vocale, normalisation (ReplayGain).
- **Listening Party** (écoute synchronisée avec des amis).

---

## 5. Navigation : les 7 onglets

GagMusic a **7 onglets seulement** (contre plus de 30 dans Namida). Chaque onglet est développé et spécifié un par un : ✅ Accueil (§5.1) et Bibliothèque (§5.2) sont faits ; les suivants arrivent au fur et à mesure.

| # | Onglet | Rôle (proposé) | État de la spécification |
|---|---|---|---|
| 1 | **Accueil** | Page d'entrée : recommandations et raccourcis vers la musique | ✅ Spécifié en §5.1 |
| 2 | **Bibliothèque** | Tous les titres locaux (liste, tri, filtres, recherche, sélection multiple) | ✅ Spécifié en §5.2 |
| 3 | **Artistes** | Index (grille ronde), page d'artiste Namida + Top 10 | ✅ Spécifié en §5.3 |
| 4 | **Album** | Albums en grille, détail d'un album | ⏳ À spécifier |
| 5 | **Playlist** | Playlists de l'utilisateur, création/édition | ⏳ À spécifier |
| 6 | **Listening Party** | Écoute synchronisée avec des amis (réseau local / en ligne) | ⏳ À spécifier — fonctionnalité avancée, probablement V1+ |
| 7 | **YouTube** | Recherche et lecture de musique/vidéos YouTube | ⏳ À spécifier — voir §5.7 pour les points à trancher |

**Hors onglets, mais toujours accessibles :**
- **Paramètres** : via l'icône ⚙️ de l'Accueil (thèmes Nova, audio, bibliothèque, données, à propos).
- **Player & Mini-player** : depuis n'importe quel onglet (toucher un titre → lecture, mini-player en bas) — spécifiés en §5.8.
- **Statistiques** : via l'icône 📊 de l'Accueil.

### Parcours principal (MVP)

1. L'utilisateur ouvre GagMusic → onglet **Accueil** (recommandations, derniers ajouts, favoris).
2. Il parcourt **Bibliothèque / Artiste / Album / Playlist** pour choisir sa musique.
3. Il touche un titre → **lecture** immédiate, mini-lecteur en bas de l'écran.
4. Il ouvre le **lecteur plein écran** (pochette, progression, contrôles, file d'attente).
5. Il peut changer de **thème** dans les Paramètres (aperçu en direct).
6. À la fermeture, la **file et la position** sont restaurées à la réouverture.

### 5.1 Onglet 1 — Accueil (spécification détaillée)

#### 5.1.1 Inspiration Namida (idées, pas de code)

L'écran d'accueil de Namida (`home_page.dart`) fonctionne ainsi :
- Un grand titre en haut ("Namida"), avec deux icônes : statistiques et configuration de l'accueil.
- En dessous, une série de **sections horizontales** (listes qui défilent de gauche à droite), chacune avec un titre et une icône : *Mixes*, *Écoutes récentes*, *Top récents*, *Souvenirs perdus*, *Files récentes*, *Ajoutés récemment*, *Albums récents*, *Artistes récents*, *Épinglés*.
- L'ordre des sections est **configurable** par l'utilisateur (glisser-déposer).
- Chaque carte montre une pochette, un titre, et un bouton lecture.
- Défilement fluide (slivers), actualisation en tirant vers le bas, effet de chargement (shimmer).

GagMusic reprend **ces idées** (sections horizontales, cartes avec pochettes, ordre configurable) mais avec **moins de sections**, adaptées à une bibliothèque 100 % locale, et un design aux couleurs Nova.

#### 5.1.2 Maquette textuelle de l'Accueil GagMusic

```
┌─────────────────────────────────┐
│ GagMusic        [📊] [⚙️]        │  ← titre + stats + config accueil
│                                 │
│ ▶ Reprendre la lecture          │  ← carte "Continuer" (si lecture en cours)
│   [pochette] Titre — Artiste    │
│                                 │
│ Mix pour toi                    │  ← section horizontale
│ [carte] [carte] [carte] [carte] │
│                                 │
│ Écoutés récemment                │  ← section horizontale
│ [carte] [carte] [carte] [carte] │
│                                 │
│ Ajoutés récemment                │  ← section horizontale
│ [carte] [carte] [carte] [carte] │
│                                 │
│ Tes playlists                   │  ← section horizontale
│ [carte] [carte] [carte] [carte] │
│                                 │
│ Artistes à redécouvrir           │  ← section horizontale
│ [carte] [carte] [carte] [carte] │
└─────────────────────────────────┘
   [mini-lecteur si lecture en cours]
```

#### 5.1.3 Sections proposées (ordre par défaut, configurable)

| Ordre | Section | Contenu | Source des données |
|---|---|---|---|
| 1 | **Continuer la lecture** | Le titre en cours / dernier titre écouté, avec bouton lecture | Historique local |
| 2 | **Mix pour toi** | 3 mixes automatiques : *Top écoutés*, *Favoris*, *Sélection aléatoire* | Historique + favoris |
| 3 | **Écoutés récemment** | Derniers titres écoutés (cartes pochette + titre + artiste) | Historique local |
| 4 | **Ajoutés récemment** | Derniers fichiers ajoutés à la bibliothèque | Date d'ajout des fichiers |
| 5 | **Tes playlists** | Playlists épinglées par l'utilisateur | Playlists locales |
| 6 | **Artistes à redécouvrir** | Artistes écoutés il y a longtemps, pas récemment | Historique (type "Lost Memories" de Namida, simplifié) |

Chaque section :
- affiche un **titre** + une **icône**,
- défile **horizontalement** (cartes de ~120–160 px),
- un toucher sur une carte **lance la lecture** (ou ouvre le détail : album/artiste/playlist),
- un bouton **lecture** sur la carte lance la lecture sans ouvrir le détail,
- un bouton **"Tout voir"** (flèche) mène vers l'onglet correspondant (Bibliothèque, Album, Artiste, Playlist).

#### 5.1.4 En-tête de l'Accueil

- **Titre "GagMusic"** en grand (comme "Namida" chez Namida), aux couleurs du thème actif (`primary` / `accent`).
- **Icône statistiques** (📊) → ouvre les statistiques simples (nombre de titres, temps d'écoute, top écoutés). *Peut être reporté en V1 si on veut un MVP plus simple.*
- **Icône configuration** (⚙️) → dialogue pour **réordonner / afficher / masquer** les sections de l'accueil (comme chez Namida). Choix sauvegardé.

#### 5.1.5 États de l'écran

| État | Comportement |
|---|---|
| **Bibliothèque vide** (premier lancement) | Message de bienvenue + bouton "Scanner ma musique" (demande la permission, puis scan). Aucune section vide affichée. |
| **Chargement** | Cartes "fantômes" (shimmer) pendant le scan/lecture de la base. |
| **Normal** | Sections avec données. Une section sans données est **masquée** automatiquement. |
| **Actualisation** | Tirer vers le bas pour re-scanner / rafraîchir les sections. |

#### 5.1.6 Interactions

- **Toucher une carte** → lecture immédiate du titre / ouverture du détail (album, artiste, playlist).
- **Bouton lecture sur une carte** → lecture de la section entière (file d'attente = la section).
- **Appui long sur une carte** → menu contextuel : *Lire ensuite*, *Ajouter à une playlist*, *Ajouter aux favoris*, *Voir l'artiste / l'album*.
- **Glisser une section** (dans la configuration) → réordonner les sections.

#### 5.1.7 Thèmes (Nova)

- L'accueil utilise les couleurs du thème actif : fond `background`, cartes `surface`, titres `text`, accents et boutons `primary` / `accent`, halo `glow` pour les effets lumineux (par exemple le bouton lecture).
- Aucune couleur codée en dur : tout vient du thème choisi dans les Paramètres.

#### 5.1.8 Ce que GagMusic **ne** reprend **pas** de Namida (Accueil)

- Pas de sections YouTube (abonnements, notifications, chaînes).
- Pas de "Votre année" (bannière récapitulatif annuel) dans le MVP.
- Pas de playlists intelligentes complexes dans le MVP (juste les 3 mixes simples).
- Pas de sections vidéo.

#### 5.1.9 Données nécessaires (à prévoir dans la base locale)

- Historique d'écoute (titre, date, durée écoutée) → pour *Écoutés récemment*, *Mix pour toi*, *Artistes à redécouvrir*.
- Date d'ajout des fichiers → pour *Ajoutés récemment*.
- Favoris → pour le mix *Favoris*.
- Playlists épinglées → pour *Tes playlists*.
- Ordre des sections choisi par l'utilisateur → préférences locales.

#### 5.1.10 Critères d'acceptation (Accueil)

1. Au premier lancement (bibliothèque vide), l'accueil affiche le message de bienvenue et le bouton de scan.
2. Après le scan, au moins les sections *Écoutés récemment* (si historique), *Ajoutés récemment* et *Tes playlists* (si existantes) s'affichent.
3. Toucher une carte lance la lecture ; le mini-lecteur apparaît en bas.
4. L'ordre des sections peut être modifié dans la configuration et est conservé après fermeture.
5. Changer de thème dans les Paramètres recolorie immédiatement l'accueil.
6. Une section sans données est masquée (pas de section vide).

### 5.2 Onglet 2 — Bibliothèque (spécification détaillée)

L'onglet Bibliothèque affiche **tous les titres audio** trouvés sur l'appareil. C'est le cœur du lecteur : c'est ici qu'on parcourt sa musique au quotidien. Chez Namida, la page équivalente ("Tracks") est celle des titres avec tri, recherche et sélection multiple ; GagMusic reprend ces idées avec une interface plus simple.

#### 5.2.1 Inspiration Namida (idées, pas de code)

La page "Tracks" de Namida fonctionne ainsi :

- **Barre d'en-tête fixe** avec, à gauche : un **compteur** de titres (`123 titres`, ou `45/123` quand un filtre est actif) sous forme de pastille cliquable ; à droite : un **bouton de tri** (menu déroulant qui affiche le critère actif et la flèche de sens), une **icône recherche** (le champ de recherche s'ouvre sous la barre), l'**icône grille/liste** (bascule d'affichage) et l'icône ⚙️ de configuration des tuiles.
- **Tri très riche** : titre, album, artiste, année, ajout, modification, durée, bitrate, sample rate, taille, note, favoris, plus écoutés, derniers écoutés, premier écoute, n° de piste, etc. (plus de 30 critères) + tri inversé + « aléatoire » quotidien.
- **Recherche dans la liste** avec filtres par champ (titre, album, artiste, genre, année…).
- **Filtres rapides** par "puces" en haut de la liste (variantes de la page, ex. musique / vidéos).
- **Tuiles de titre** : pochette à gauche, titre + artiste (parfois album), durée, bouton « plus » à droite, surlignage de la piste en cours.
- **Appui long sur une tuile** = entrée en **mode sélection** (sélection multiple, avec sélection par plage en glissant).
- **Index alphabétique** sur le bord droit (quand le tri est par titre/artiste/album).
- **États vides** : message « aucun titre trouvé » + bouton pour ajouter un dossier à la bibliothèque.
- **Tirer vers le bas** = relancer le scan de la bibliothèque.

#### 5.2.2 Maquette textuelle

```
┌─────────────────────────────────────┐
│ Bibliothèque                        │
│ [ 1 248 titres ]      [⇅ Tri] [🔍] [⋮≡]
│                                     │
│  (champ de recherche, si ouvert)    │
│  ┌───────────────────────────────┐  │
│  │ 🔍 Rechercher un titre…        │  │
│  └───────────────────────────────┘  │
│                                     │
│  [Tous] [Favoris] [Récents] …       │  ← filtres rapides
│                                     │
│  ┌────┬──────────────────┬──────┐   │
│  │ 🎵 │ Titre            │ 3:42 │   │
│  │    │ Artiste — Album  │  ⋮   │   │
│  ├────┼──────────────────┼──────┤   │
│  │ 🎵 │ Autre titre      │ 4:05 │   │
│  │    │ Artiste          │  ⋮   │   │
│  └────┴──────────────────┴──────┘   │
│  [mini-lecteur]                     │
└─────────────────────────────────────┘
```

#### 5.2.3 Barre d'en-tête

| Élément | Comportement |
|---|---|
| **Compteur** | Pastille « *N* titres » ; devient « *N*/*total* titres » quand un filtre ou une recherche est actif. Toucher = remonter en haut de liste. |
| **Bouton Tri** | Ouvre un menu : liste des critères de tri (voir §5.2.4), coche sur le critère actif, **flèche** pour inverser le sens, bouton « Réinitialiser » (titre A→Z). |
| **Icône Recherche** | Ouvre / ferme le champ de recherche sous la barre (animation courte). Le clavier est focalisé automatiquement. Le bouton ✕ efface et referme. |
| **Icône Grille/Liste** | Bascule liste (défaut) ↔ grille de pochettes (2 colonnes). Le choix est mémorisé. |
| **Icône ⋮ (appui)** | Menu : *Sélectionner*, *Tout lire*, *Lecture aléatoire*, *Rechercher…*, *Re-scanner la bibliothèque*, *Trier par…* |

#### 5.2.4 Critères de tri (proposés, volontairement limités)

GagMusic n'a pas besoin des 30 tris de Namida. Proposition de **10 critères** :

| # | Critère | Sens par défaut |
|---|---|---|
| 1 | **Titre** (A→Z) | croissant *(défaut)* |
| 2 | **Artiste** (A→Z) | croissant |
| 3 | **Album** (A→Z) | croissant |
| 4 | **Date d'ajout** (plus récent d'abord) | décroissant |
| 5 | **Durée** | croissant |
| 6 | **Année** | décroissant |
| 7 | **Favoris d'abord** (puis titre) | — |
| 8 | **Plus écoutés** | décroissant |
| 9 | **Derniers écoutés** | décroissant |
| 10 | **Aléatoire** (mélange stable de la session) | — |

> ⚠️ À valider : en ajouter (genre, format, bitrate, chemin de fichier) ou en retirer ? Le tri par **album** implicite (voir §5.2.5) est un point de goût.

Chaque tri mémorise son **sens** (croissant/décroissant) et le **dernier tri choisi** est restauré à la réouverture de l'app.

#### 5.2.5 Affichage des titres

**Mode liste (défaut)** — une tuile par titre :

```
[Pochette 48px]  Titre du morceau                   3:42   [⋮]
                 Artiste • Album
```

- **Pochette** : image de l'album, arrondie ; icône ♪ par défaut si absente.
- **Titre** en gras, **artiste • album** en secondaire (l'album masquable dans les réglages d'affichage des tuiles).
- **Durée** à droite (mm:ss), **bouton ⋮** pour les actions.
- **Piste en cours** : titre coloré (`primary`) + petite barre/icône d'égaliseur ; la tuile reste surlignée en `surface`.
- **Séparateurs de groupe** (« A », « B », « C »… ou nom d'album) quand le tri s'y prête, comme l'index alphabétique de Namida.
- Hauteur de tuile fixe pour un défilement fluide.

**Mode grille** — 2 colonnes de pochettes carrées avec titre + artiste en dessous ; idéal pour parcourir les albums de la bibliothèque.

#### 5.2.6 Filtres rapides (puces)

Sous la barre, une rangée de puces défilant horizontalement :

| Puce | Effet |
|---|---|
| **Tous** *(défaut)* | Tous les titres |
| **Favoris** | Uniquement les titres marqués favoris |
| **Récents** | Titres écoutés dans les 7 derniers jours |
| **Récemment ajoutés** | Titres ajoutés dans les 7 derniers jours |
| **Jamais écoutés** | Titres sans écoute dans l'historique |
| **Playlists** | *(accès rapide vers l'onglet Playlist — optionnel)* |

Une seule puce active à la fois ; la puce active est colorée avec `primary`.

#### 5.2.7 Recherche

- Champ de recherche qui **filtre en direct** la liste au fil de la frappe (sans bouton « valider »).
- Recherche par défaut sur : **titre, artiste, album**.
- Un bouton « filtres avancés » (dans le champ ou à côté) permet d'ajouter : **genre**, **année**, **dossier/nom de fichier**. *(Optionnel — peut être reporté en V1.)*
- Recherche **insensible à la casse et aux accents** (« coeur » trouve « cœur », « beyonce » trouve « Beyoncé »).
- Message « Aucun résultat pour “xyz” » + bouton « Effacer la recherche ».

#### 5.2.8 Actions sur un titre

**Toucher** → lecture immédiate, **file d'attente = la liste affichée** (dans l'ordre courant), en commençant par ce titre.

**Bouton ⋮ / appui long sur ⋮** → menu d'actions :

| Action | Description |
|---|---|
| **Lire** | Lancer ce titre seul |
| **Lire ensuite** | Insérer juste après le titre en cours |
| **Ajouter à la file** | Ajouter en fin de file |
| **Ajouter à une playlist…** | Sélecteur de playlist |
| **Ajouter aux favoris / Retirer** | Bascule le favori |
| **Voir l'album** | Ouvre l'album dans l'onglet Album |
| **Voir l'artiste** | Ouvre l'artiste dans l'onglet Artiste |
| **Détails** | Infos du fichier : format, bitrate, taille, chemin, tags |
| **Partager** | Partage du fichier via Android |

**Appui long sur la tuile** (hors bouton ⋮) → **mode sélection multiple** :

- Une barre de sélection remplace l'en-tête : compteur « *N* sélectionnés », bouton ✕, menu d'actions groupées.
- Toucher d'autres tuiles les ajoute/retire.
- **Sélection par plage** : maintenir puis glisser sur plusieurs tuiles les sélectionne toutes *(comme Namida — ⚠️ option de confort, à valider)*.
- Actions groupées : *Lire*, *Lire ensuite*, *Ajouter à la file*, *Ajouter à une playlist*, *Ajouter aux favoris*, *Partager*.

#### 5.2.9 États de l'écran

| État | Comportement |
|---|---|
| **Bibliothèque vide** (aucun fichier) | Illustration/emoji + « Aucune musique trouvée » + bouton **« Scanner ma musique »** (demande la permission puis lance le scan). |
| **Scan en cours** | Barre de progression « Analyse de la bibliothèque… 132/480 » + liste qui se remplit en direct. |
| **Liste pleine** | Tuiles normales. |
| **Recherche sans résultat** | « Aucun résultat » + bouton effacer. |
| **Chargement** | Squelettes de tuiles (shimmer) au tout premier lancement. |
| **Erreur de permission** | Carte explicative + bouton « Ouvrir les réglages » + relance de la demande. |

#### 5.2.10 Thèmes (Nova)

- Fond `background`, barre d'en-tête `surface`, tuiles `surface` avec un léger éclat `glow` sur la piste active.
- Texte titre `text`, sous-titre `textSecondary`, puces actives `primary`, compteur `accent`.
- En thème clair (Pink Y2K, Cloud Nine), le contraste est calculé automatiquement à partir de `text` / `textSecondary`.
- Aucune couleur codée en dur.

#### 5.2.11 Données nécessaires

- Liste des titres (chemin, titre, artiste, album, durée, année, pochette, date d'ajout).
- Historique d'écoute (pour *Plus écoutés*, *Derniers écoutés*, *Jamais écoutés*).
- Favoris.
- Réglage du tri actif + sens + mode d'affichage (liste/grille) sauvegardés dans les préférences.

#### 5.2.12 Critères d'acceptation (Bibliothèque)

1. Tous les fichiers audio de l'appareil apparaissent après le scan, avec titre, artiste, album, durée et pochette.
2. Le compteur affiche le bon nombre de titres, et « N/total » en cas de filtre.
3. Les 10 critères de tri fonctionnent et le sens peut être inversé.
4. La recherche filtre la liste en direct, insensible à la casse et aux accents.
5. Toucher un titre lance la lecture avec la file = liste affichée.
6. Appui long ouvre le mode sélection multiple avec les actions groupées.
7. Le menu ⋮ propose les 10 actions listées et elles fonctionnent.
8. Les états vide / scan / recherche sans résultat s'affichent correctement.
9. Le mode liste ↔ grille est conservé après réouverture de l'app.
10. L'écran se recolore immédiatement au changement de thème Nova.

### 5.3 Onglet 3 — Artistes (spécification détaillée)

> **Sources :** la **structure et les interactions viennent de Namida uniquement** (onglet Artistes + page d'un artiste + sous-page de ses morceaux). Le **Top 10** vient de la conception **GagMusic** (`05-artistes.md`, validée) et est **inséré** dans la page Namida.
> **Analysé dans Namida :** `artists_page.dart` (grille, sélecteur Artiste / Artiste d'album / Compositeur, compteurs), `artist_card.dart` (carte ronde, image, sous-texte), `artist_tracks_subpage.dart` (page d'artiste : en-tête, `SubpageInfoContainer`, bannière, 4 rubriques d'albums, liste de morceaux), `_yearsRangeFormatted`.
> Marqueurs : ✅ validé · 🔶 proposé · ❓ ouvert.

#### 5.3.1 Principe : ce que Namida apporte

Namida **ne fait pas** de l'artiste une page « riche » (pas de biographie, pas de records, pas de Top 10). Son modèle est **sobre et efficace** :

1. **Un index** : grille de cartes rondes, avec un **sélecteur de type** (Artiste / Artiste d'album / Compositeur).
2. **Une page d'artiste** : en-tête avec portrait + nom + **plage d'années** + nombre de morceaux et durée, puis **4 rubriques d'albums repliables**, puis **la liste complète des morceaux**.
3. **Rien d'autre.** La page est une **continuité de la liste**, pas un tableau de bord.

C'est cette sobriété qu'on retient. On y **ajoute** le Top 10 (GagMusic), qui est la seule chose que Namida n'a pas.

#### 5.3.2 Index des artistes — structure Namida ✅

**En-tête (barre `ExpandableBox`)**

| Élément | Règle Namida |
|---|---|
| **Pastille de type** (à gauche) | Ouvre un menu : **Artiste** · **Artiste d'album** · **Compositeur**. La pastille affiche l'icône du type et le **compteur** : `128 artistes`, ou `45/128 artistes` quand un filtre est actif. |
| **Champ de recherche** | Filtre les artistes **en direct** (`filterArtists`) |
| **Bouton Tri** | Ouvre le menu de tri, avec **flèche d'inversion** du sens |
| **Icône grille** | Change le nombre de colonnes (`ChangeGridCountWidget`) |

**Grille**

- `SliverGrid` à **colonnes fixes** (2 en portrait par défaut, réglable).
- **Cartes rondes** : le portrait est **carré forcé puis arrondi en cercle** (`isCircle: true`), avec une **bordure** (`ContainerWithBorder`) et un **flou de fond** de 8 px.
- **Sous la photo** : le **nom** de l'artiste, plus un **texte optionnel** (`bottomCenterText`) — dans Namida c'est souvent le nombre de morceaux.
- **Sans photo** : une **icône** au centre (`displayIcon: true`) — jamais une pochette d'album présentée comme un portrait.
- **Animation** : les cartes apparaissent en cascade au défilement (`AnimatingGrid`).

**Interactions sur une carte**

| Geste | Action Namida |
|---|---|
| **Toucher** | Ouvre la page de l'artiste (avec **animation Hero** sur le portrait, tag `artist_{nom}`) — **ne lance pas** de musique |
| **Appui long** | Ouvre le **dialogue de l'artiste** (menu) |
| **Clic droit** (desktop) | Même chose que l'appui long (`enableSecondaryTap`) |

#### 5.3.3 Page d'un artiste — en-tête (Namida) ✅

Structure exacte de `artist_tracks_subpage.dart` :

```
┌─────────────────────────────────────────┐
│  ▓▓▓▓▓▓▓▓ BANNIÈRE FLOUTÉE ▓▓▓▓▓▓▓▓    │ ← bannière pleine largeur
│         ╭─────────╮                     │
│         │ PORTRAIT│  (rond, Hero)       │
│         ╰─────────╯                     │
│           Namida                        │ ← nom de l'artiste
│        2016 – 2024                      │ ← plage d'années
│    128 morceaux – 8 h 42 min            │ ← compteur collant
├─────────────────────────────────────────┤
│ 📁 Albums: 12                        ⤢ │ ← rubrique repliable
│    [carte] [carte] [carte] →            │
│ 📁 EP: 3                             ⤢ │
│ 📁 Singles: 24                       ⤢ │
│ 📁 Apparaît sur: 5                   ⤢ │
├─────────────────────────────────────────┤
│  1  Titre du morceau        3:42   ⋮    │ ← liste complète des morceaux
│     Album                   ♡           │
│  2  ...                                 │
└─────────────────────────────────────────┘
```

**Composants et leurs règles**

| Élément | Règle Namida |
|---|---|
| **Bannière** | Image de fond **pleine largeur**, `cover`, **non arrondie** (`borderRadius: 0`) — donne une identité visuelle forte à la page |
| **Portrait** | **Rond**, avec bordure, **Hero** depuis la carte de l'index, **cliquable pour agrandir en plein écran** (`NamidaArtworkExpandableToFullscreen`) |
| **Nom** | Titre de la page, **aussi le titre de la route** (back button l'affiche) |
| **Sous-titre** | **Plage d'années** calculée sur les morceaux : `2016 – 2024`, ou une seule année, ou **rien** si aucune année connue (algorithme : min/max des `year`, les zéros ignorés) |
| **Menu ⋮ de l'en-tête** | Ouvre le **dialogue de l'artiste** (`showArtistDialog`) |
| **Barre de recherche collante** | Sous l'en-tête, elle reste fixée : `128 morceaux - 8 h 42 min` + recherche + tri |
| **Tri des albums** | Réglable par **appui long sur l'icône de la rubrique** (`_AlbumsRowLeading`) ; choix mémorisé globalement (`artistAlbumsSort`) |

**Le header est-il collant ?** Non : l'en-tête défile, **la barre de recherche/morceaux reste** (`stickyHeader`). C'est un détail Namida qu'on garde.

#### 5.3.4 Les 4 rubriques d'albums (Namida) ✅

Namida découpe la discographie locale en **4 blocs repliables**, dans cet ordre fixe :

| # | Rubrique | Icône | Contenu |
|---|---|---|---|
| 1 | **Albums** | `music_dashboard` | Albums complets de l'artiste |
| 2 | **EP** | `music_playlist` | EP |
| 3 | **Singles** | `music_square` | Singles |
| 4 | **Apparaît sur** | `format_circle` | Participations (albums d'autres artistes) |

**Comportement de chaque bloc**

- En-tête : **icône** + **`Titre: N`** + bouton **⤢ (voir tout)** + **chevron**.
- Le **chevron** ouvre/replie ; l'état est **mémorisé par rubrique** (`artistAlbumsExpanded`, `artistEpsExpanded`, `artistSinglesExpanded`).
- **Si la rubrique est vide, elle n'est pas affichée du tout.**
- Une rubrique **replié garde son en-tête et son compteur**.
- **« Apparaît sur » est ouvert d'office** seulement si les trois autres rubriques sont vides (`extrasInitiallyExpanded`).
- Contenu ouvert : **liste horizontale** de cartes de **98 × 134 px**, hauteur de rangée **140 px**, défilement horizontal.
- Le bouton **⤢** ouvre une **page de résultats** avec tous les albums de la rubrique (`AlbumCustomResultsPage`).
- **Appui long sur l'icône** de la rubrique → menu de **tri des albums** (`_ArtistAlbumsSortMenu`).

> Namida distingue donc **Albums / EP / Singles / Apparaît sur** — c'est **exactement** la même découpe que GagMusic (§5.3.8 de la version précédente). **On garde cette découpe à 4 rubriques.**

#### 5.3.5 La liste des morceaux (Namida) ✅

- **Tous les morceaux de l'artiste**, une tuile par morceau, **même présentation que la Bibliothèque** : pochette, titre, album, durée, cœur, ⋮.
- **Barre collante** au-dessus : `N morceaux - durée totale` + recherche + tri.
- **Toucher un morceau** → lecture, **file = tous les morceaux de l'artiste**, ce titre actif.
- **Appui long** → sélection multiple (comme partout).
- La recherche filtre **dans la page**, sans quitter l'artiste.

> 🔑 **Point important :** dans Namida, la page d'artiste **n'a pas de bouton « Bibliothèque de l'artiste »** séparé. La liste **est** la page. GagMusic avait fait une sous-page dédiée ; **Namida n'en a pas besoin** — on suit Namida.

#### 5.3.6 Le Top 10 (GagMusic) — où et comment l'insérer

**Le problème :** Namida n'a **aucun Top 10**. Il faut donc choisir **où** le placer sans casser la structure Namida.

**Décision : le Top 10 se place entre l'en-tête et les rubriques d'albums, sous forme d'un bloc repliable de même style que les 4 rubriques.**

```
┌─────────────────────────────────────────┐
│  ▓▓▓ BANNIÈRE ▓▓▓                       │
│         ╭─────────╮                     │
│         │ PORTRAIT│                     │
│         ╰─────────╯                     │
│           Namida                        │
│        2016 – 2024                      │
├─────────────────────────────────────────┤
│ 🏆 Top 10                             ⤢ │  ← NOUVEAU (GagMusic)
│    [1] [2] [3] [4] [5] →  (horizontal) │
├─────────────────────────────────────────┤
│ 📁 Albums: 12                        ⤢ │  ← Namida
│ 📁 EP: 3                             ⤢ │
│ 📁 Singles: 24                       ⤢ │
│ 📁 Apparaît sur: 5                   ⤢ │
├─────────────────────────────────────────┤
│  128 morceaux - 8 h 42 min    🔍  ⇅     │
│  1  Titre du morceau        3:42   ⋮    │
│  2  ...                                 │
└─────────────────────────────────────────┘
```

**Pourquoi cet emplacement ?**

| Option | Verdict |
|---|---|
| **Avant les rubriques** (retenu) | Le Top 10 est **ce que l'utilisateur veut voir en premier** sur un artiste (« qu'est-ce que j'écoute le plus de lui ? »). Il reste repliable, donc il ne gêne pas. |
| Après les rubriques | Aurait obligé à faire défiler 4 carrousels d'albums avant d'atteindre le Top 10 — incohérent avec l'objectif. |
| En bas, avant la liste des morceaux | Se serait noyé au milieu de 128 morceaux. |
| Dans la liste elle-même | Aurait cassé la liste alphabétique et le tri des morceaux. |

**Règles du bloc Top 10**

- **Même composant** que les rubriques d'albums : repliable, avec **icône trophée**, titre **`Top 10`**, compteur, bouton **⤢**, chevron.
- **État replié mémorisé** comme les autres rubriques.
- **Liste horizontale** de cartes **numérotées 1 → 10**.
- Chaque carte : **numéro en gros** (style podium), **pochette carrée**, **titre**, **artiste**, **nombre d'écoutes** (`42 écoutes`).
- **Toucher une carte** → lecture du Top 10 avec ce titre actif.
- **⤢** → page pleine avec le Top 10 complet.
- **Bloc masqué** s'il n'y a **aucun historique** (jamais de classement inventé).
- **Si moins de 10 titres admissibles** : on affiche ceux qui existent (`Top 5`, `Top 3`…).

**Critère de classement (validé GagMusic, conservé tel quel)**

- Classement par **nombre d'écoutes personnelles**, **décroissant**.
- **Une écoute = 1 minute réellement jouée** dans un même passage, maximum une écoute par passage.
- Pauses et sauts en avant **n'ajoutent rien**.
- **Pause simple = même passage** ; **après arrêt complet de l'app, reprise = nouveau passage**.
- Horodatage **au moment où la minute est atteinte**.
- Seuls les titres **locaux, disponibles et non masqués**.
- **Jamais** de popularité mondiale, jamais de titre absent de la collection.
- **Durée < 60 s exclue** (filtre global).
- ❓ **Période de calcul** : Namida ne calcule pas de Top ; GagMusic laissait la période ouverte. 🔶 Proposition : **toutes les écoutes, sans limite de temps**, avec un filtre optionnel par période (7 jours / 30 jours / 1 an / tout) dans le ⤢. Départage des égalités : **dernière écoute la plus récente d'abord**.

#### 5.3.7 Le dialogue de l'artiste (Namida) ✅

Namida ouvre un **dialogue** (pas une page) par **appui long sur une carte** ou par le **⋮ de la page d'artiste** (`showArtistDialog`). 🔶 Contenu proposé pour GagMusic, calqué sur le dialogue de morceau de Namida :

| Action | Effet |
|---|---|
| **Lire l'artiste** | File = tous ses morceaux admissibles, lecture immédiate |
| **Aléatoire** | Idem, ordre mélangé |
| **Lire ensuite** | Insérer tous ses morceaux après le titre en cours |
| **Ajouter à une playlist** | Sélecteur de classiques |
| **Changer la photo** | Choix parmi plusieurs propositions (règle GagMusic : jamais imposer la première) |
| **Partager** | Partage du nom de l'artiste |
| **Détails** | Nom, nombre de morceaux, d'albums, durée totale, plage d'années |

#### 5.3.8 Ce que Namida apporte de plus que la version GagMusic

| Apport Namida | Pourquoi on le garde |
|---|---|
| **Bannière pleine largeur** + portrait rond | Beaucoup plus identitaire qu'un simple portrait centré |
| **Plage d'années** (`2016 – 2024`) | Information immédiate, gratuite (déjà dans les tags) |
| **Sélecteur Artiste / Artiste d'album / Compositeur** | Trois façons légitimes de regrouper la musique — Namida a raison de les proposer |
| **Barre collante** `N morceaux - durée` | On garde le contexte en défilant 128 lignes |
| **État replié mémorisé par rubrique** | Confort réel sur les gros artistes |
| **Rubrique invisible si vide** | Pas de « Albums: 0 » inutile |
| **Tri des albums par appui long sur l'icône** | Discret mais puissant |
| **Bouton ⤢ vers une page complète** | Indispensable quand un artiste a 24 singles |

#### 5.3.9 Ce qu'on ne reprend PAS de Namida

- **Page « Discover »** (`DiscoverPage`) accessible depuis le menu de type — hors périmètre.
- **Carte d'artiste avec sous-texte variable** sur l'accueil — traité au §5.1.
- **Groupes de tri par compositeur** comme type principal — on le garde en option, pas par défaut.
- **Vidéo** et mélanges local/YouTube.

#### 5.3.10 Décisions à prendre

| # | Question | Proposition |
|---|---|---|
| A1 | Le **sélecteur de type** (Artiste / Artiste d'album / Compositeur) : on le garde complet ? | 🔶 **Oui** — les 3, avec **Artiste** par défaut |
| A2 | Le **Top 10** avant ou après les rubriques ? | 🔶 **Avant** (§5.3.6) — c'est l'info la plus demandée |
| A3 | Le Top 10 est-il **replié par défaut** sur un artiste avec beaucoup d'albums ? | 🔶 **Ouvert par défaut** — c'est la valeur ajoutée de la page |
| A4 | Période de calcul du Top 10 | 🔶 **Tout l'historique** + filtre optionnel dans le ⤢ |
| A5 | Garde-t-on la **biographie** (validée GagMusic) ? | 🔶 **Oui, mais optionnelle** : un bouton « Biographie » dans l'en-tête ou le dialogue, pas un bloc qui pousse les albums vers le bas |
| A6 | Bannière : **image de l'artiste** ou **pochette du morceau du Top 1** ? | 🔶 **Photo de l'artiste** si elle existe, sinon **dégradé du thème** — jamais une pochette d'album en guise de portrait |

#### 5.3.11 Critères d'acceptation (Artistes)

1. L'index est une **grille de cartes rondes** avec photo, bordure et nom ; sans photo → **icône**, jamais une pochette d'album.
2. La **pastille de type** propose Artiste / Artiste d'album / Compositeur et affiche le **compteur** (`128 artistes` ou `45/128 artistes`).
3. La **recherche** filtre l'index en direct ; le **tri** est inversable.
4. **Toucher une carte** ouvre la page **sans lancer de musique**, avec **animation Hero** du portrait.
5. **Appui long** ouvre le **dialogue de l'artiste**.
6. La page affiche : **bannière**, **portrait rond**, **nom**, **plage d'années** (`2016 – 2024`), et la **barre collante** `N morceaux - durée`.
7. Les **4 rubriques** (Albums, EP, Singles, Apparaît sur) sont **repliables indépendamment**, **mémorisées**, **masquées si vides**, et gardent **en-tête + compteur** quand repliées.
8. Le bouton **⤢** d'une rubrique ouvre la **page complète** de cette catégorie.
9. Le **bloc Top 10** apparaît **avant les rubriques**, repliable, mémorisé, **masqué sans historique**.
10. Le Top 10 est classé par **nombre d'écoutes personnelles décroissant**, uniquement des titres **locaux, disponibles, non masqués, ≥ 60 s**.
11. **Toucher un titre du Top 10** lance le Top 10 avec ce titre actif.
12. La **liste des morceaux** occupe le reste de la page, avec la **même tuile que la Bibliothèque** ; la recherche filtre dans la page.
13. **Toucher un morceau** lance la lecture avec **tous les morceaux de l'artiste** en file.
14. La page **se recolore** au changement de thème (bannière, cartes, socle, accents).
15. **Aucune fonction de la version GagMusic qui n'existait pas dans Namida n'est imposée** : la « Bibliothèque de l'artiste » en sous-page disparaît au profit de la liste intégrée.

### 5.7 Onglet 7 — YouTube (avant-projet, à trancher ensemble)

L'onglet YouTube fait entrer GagMusic dans le streaming. C'est le plus délicat du projet, donc voici ce qu'il faut décider **avant** de le spécifier en détail.

**Ce que Namida propose (idées seulement, aucun code) :** accueil YouTube, abonnements de chaînes, notifications de nouvelles vidéos, playlists YouTube, téléchargements, et intégration de la musique YouTube dans la bibliothèque.

**Ce que je propose pour GagMusic (à valider) :**
- Recherche YouTube (titres, artistes, vidéos) et lecture du flux audio.
- Sauvegarde de titres YouTube dans une playlist GagMusic.
- Abonnements aux chaînes et page d'accueil YouTube simplifiée.
- Pas de téléchargement hors ligne dans un premier temps (voir ci-dessous).

**Points à trancher (important) :**

| Point | Enjeu |
|---|---|
| **Lecture du flux** | YouTube ne propose pas d'API publique de lecture audio. Les lecteurs tiers contournent cela via des bibliothèques non officielles — **fragiles** (cassent souvent) et **contraires aux conditions d'utilisation de YouTube**. |
| **Téléchargement** | Télécharger de la musique YouTube viole les CGU et pose problème côté droits d'auteur. Je ne recommande **pas** de le mettre dans le MVP. |
| **Alternative propre** | On peut prévoir une **intégration YouTube "officielle"** (lecture via le lecteur YouTube intégré, liens vers l'app YouTube) ou, mieux, un onglet **streaming** compatible Subsonic/Jellyfin plus tard. |

**Recommandation :** garder l'onglet YouTube dans la navigation (tu l'as demandé), mais le **spécifier en dernier**, une fois les 6 autres onglets solides — et décider ensemble s'il s'agit d'une vraie lecture intégrée (avec le risque CGU) ou d'une intégration légère. Je marque donc son état comme "à spécifier + décision CGU requise".

### 5.8 Player & Mini-player (transverse — accessible depuis tous les onglets)

> **Source de cette fiche :** la conception **déjà validée par toi dans GagMusic** (`docs/conception/03-player-et-mini-player.md`, branche `GagMusic-next-v0.3.0`), complétée par les idées d'organisation de Namida. **Exception : la file d'attente (§5.8.6) s'inspire UNIQUEMENT de Namida.** Les points marqués ✅ sont **validés** (ne pas les rediscuter sans raison) ; ceux marqués 🔶 sont **proposés** et attendent ta validation. **Les 8 questions ouvertes ont été tranchées le 27 nov. 2026 — voir §5.8.9.**
> **Captures de référence :** `docs/references/gagmusic-player/` (page principale, mode immersif, page paroles).

#### 5.8.1 Principe commun ✅

Le mini-player et le player plein écran sont **deux présentations d'un même lecteur** : ils partagent le morceau, la position, l'état lecture/pause, la file d'attente et les modes de lecture.

- Ouvrir ou réduire le player plein écran **ne relance pas** le morceau et **ne remplace pas** la file.
- Le player **n'est pas un huitième onglet** : il se superpose à la page consultée.
- Le réduire permet de retrouver l'onglet et la page précédents.

#### 5.8.2 Mini-player — validé ✅

**Position et visibilité**

- Barre compacte **au-dessus de la navigation principale**, quelle qu'en soit la forme.
- Disponible sur les onglets et pages ordinaires **dès qu'un morceau est chargé**, y compris en pause.
- **Masqué quand le player plein écran est ouvert**, pour ne pas doubler les commandes.
- **Sans morceau chargé, il n'occupe aucun espace.**
- Un morceau masqué ne reste pas représenté dans le mini-player ; si le masquage du titre actif ne laisse aucun suivant, on revient à l'état « sans morceau actif ».
- L'habillage précis (dimensions, arrondis, éventuel effet flottant) **reste à finaliser** sans remettre en cause cette base.

**Contenu ✅**

- **À gauche :** petite pochette.
- **Au centre :** titre et artiste sur **deux lignes**.
- **À droite :** **Lecture/Pause** et **Suivant** (deux boutons seulement).
- **Fine barre de progression, informative par défaut** ; le réglage précis de la position se fait dans le player complet.
- **Pas de bouton Favori** dans le mini-player : il est dans le player complet.

**Interactions ✅**

| Action sur le mini-player | Résultat |
|---|---|
| Toucher la pochette ou la zone titre/artiste | Ouvrir le player complet |
| Toucher Lecture/Pause ou Suivant | Exécuter **uniquement** la commande, sans ouvrir le player |
| Glisser vers le haut ↑ | Ouvrir le player complet |
| Glisser vers la gauche ← | Morceau suivant |
| Glisser vers la droite → | Morceau précédent |

> Ces gestes sont **propres au mini-player**. **Décidé (D1, §5.8.9)** : aucun appui long, aucun bouton ✕, aucune suppression, et le swipe bas ne fait rien.

**⚠️ Correction par rapport à la version 0.5 de ce cahier des charges :** j'avais proposé un bouton **⋮** et un **menu d'appui long** dans le mini-player. **La conception GagMusic validée les exclut** (deux boutons seulement, aucun appui long). La version GagMusic est retenue.

#### 5.8.3 Player plein écran — trois états ✅

Le player possède **une page principale** (qui alterne entre commandes visibles et mode immersif) et **une page paroles complètes**.

**A. Page principale, commandes visibles** — *capture 1*

![Page principale, commandes visibles](docs/references/gagmusic-player/player-commandes-visibles.jpg)

- **À chaque ouverture** du player plein écran, afficher cette présentation.
- Organisation de référence : **illustration en arrière-plan grand format**, **titre et artiste en haut**, **aperçu des paroles** près des commandes, **commandes regroupées dans la partie basse**.
- La présence d'une **barre de progression**, des **commandes de transport** et des **rangées d'actions** est la base d'organisation.
- Cette référence **remplace** la proposition initiale (pochette carrée isolée au centre, infos uniquement en dessous) — donc **pas de grande pochette carrée flottante** : l'illustration est le fond.

**B. Page principale, mode immersif** — *capture 2*

![Mode immersif, commandes masquées](docs/references/gagmusic-player/player-immersif.jpg)

- Après **7 secondes sans interaction tactile**, les commandes du player **disparaissent**.
- **La lecture n'est pas interrompue** par ce changement d'affichage.
- Présentation : illustration dominante, titre et artiste, aperçu des paroles, et **zone de visualisation audio**, sans rangées de boutons ni barre de progression.
- **Décidé (D2, §5.8.9)** : **onde à barres verticales**, amplitude pré-calculée, pas de spectre ; mode immersif **sans visualisation** si l'amplitude n'est pas disponible.
- Le masquage concerne **les commandes du lecteur** ; il ne définit pas à lui seul le comportement des barres système Android.
- **Un appui simple réaffiche les commandes** — sans être confondu avec une demande de pause ou de changement de morceau.
- Dans ce mode, **glisser vers le haut ↑ = morceau précédent**, **vers le bas ↓ = morceau suivant**.
- Après un swipe vertical, le player **reste en mode immersif** et actualise illustration, titre, artiste, paroles et visualisation.

**C. Page paroles complètes** — *capture 3*

![Page paroles complètes](docs/references/gagmusic-player/player-paroles-completes.jpg)

- **Glisser vers la droite →** depuis la page principale bascule vers cette page.
- Paroles sur une grande partie de l'écran, **ligne active mise en valeur**, autres lignes atténuées (quand des données synchronisées existent).
- Le morceau et sa position **restent les mêmes** : changement de page, pas de nouveau lancement.
- **Les commandes restent visibles** sur cette page, **même après 7 secondes** : le masquage automatique ne concerne **que** la page principale.
- **Glisser vers la gauche ←** revient à la page principale **avec les commandes visibles**.

**Tableau récapitulatif des transitions ✅** *(les directions = mouvement du doigt)*

| Contexte | Événement | Résultat |
|---|---|---|
| Ouverture du player | Depuis le mini-player | Page principale, commandes visibles |
| Page principale, commandes visibles | 7 s sans interaction tactile | Mode immersif, commandes masquées |
| Page principale, commandes masquées | Appui simple | Réafficher les commandes |
| Page principale, commandes masquées | Swipe ↑ | Morceau précédent ; rester en immersif |
| Page principale, commandes masquées | Swipe ↓ | Morceau suivant ; rester en immersif |
| Page principale | Swipe → | Page paroles complètes |
| Page paroles complètes | Swipe ← | Page principale, commandes visibles |
| Page paroles complètes | 7 s sans interaction | Rester sur les paroles, commandes toujours visibles |

> Les gestes verticaux de changement de morceau sont définis **uniquement quand les commandes sont masquées sur la page principale**. Ils ne s'appliquent **pas** au défilement d'une liste de paroles, ni aux lignes de la Bibliothèque.

**Maintien de l'écran allumé ✅**

- Tant que le player plein écran est **au premier plan**, **empêcher la mise en veille automatique** de l'écran.
- S'applique aux deux présentations de la page principale **et** à la page paroles, **y compris en pause**.
- Les 7 secondes d'inactivité **masquent seulement les commandes** — elles **n'éteignent pas** l'écran.
- Quand le player est réduit au mini-player ou que l'app passe en arrière-plan, **ne plus imposer** ce maintien : les règles normales d'Android reprennent.
- Le verrouillage volontaire reste possible ; il ne s'agit ni de bloquer le bouton de verrouillage, ni d'imposer la luminosité maximale.

#### 5.8.4 Boutons du player plein écran

> L'inventaire reste une **proposition**, sauf les modifications explicitement demandées : **retrait des boutons T-shirt et Cool**, amplification jusqu'à 200 %, recherche et sélection de paroles, traduction française réversible, sauvegarde des enrichissements.

**6.1 En-tête commun**

| Bouton / zone | Fonction | État |
|---|---|---|
| **Chevron vers le bas, en haut à gauche** | Réduire le player et retrouver la page précédente avec le mini-player, sans arrêter la musique ni modifier la file. Le maintien d'écran allumé cesse alors. | ✅ |
| **Curseurs, en haut à droite** | Ouvrir les **réglages audio** : égaliseur, balance et vitesse de lecture. Ne jamais modifier le fichier audio original. | 🔶 |
| **Titre et nom d'artiste de l'en-tête** | **Informations seulement** — aucun geste de navigation ajouté implicitement. Les accès Artiste/Album sont dans le menu individuel. | ✅ |

**6.2 Rangée d'actions de la page principale**

| Bouton | Fonction | État |
|---|---|---|
| **Cœur — Favori** | Ajouter/retirer des favoris, état vide/rempli cohérent avec les autres écrans. **Ne change pas la lecture.** | 🔶 |
| **Plus dans un carré — Ajouter à une playlist** | Ouvrir le sélecteur : une ou plusieurs playlists existantes, ou création rapide avec le morceau courant. **Ne remplace pas la file active.** Insertion **au début** de chaque liste, dans l'ordre, sans déplacer les entrées existantes. | 🔶 (parcours ✅, emplacement à valider) |
| **Horloge — Minuterie** | Mise en pause après une durée choisie **ou à la fin du morceau** ; afficher le temps restant ; permettre l'annulation. Ne ferme pas l'app de force. | 🔶 |
| **Menu « ⋮ »** | Menu individuel déjà défini : *Lire ensuite, Ajouter à une playlist, Définir comme sonnerie, Éditer, Cacher, Effacer, Partager, Aller dans l'album, Aller dans l'artiste*. | 🔶 |
| **❌ Boutons T-shirt et Cool** | **Retirés** de la proposition. | ✅ retirés |

> **Raccourcis du menu** 🔶 : « Aller dans l'album » / « Aller dans l'artiste » réduit le plein écran puis montre la page ciblée dans son onglet, en conservant la lecture et le mini-player. « Effacer » garde toujours la confirmation et son sens de **suppression réelle du fichier**.
> **Minuterie et veille** : une mise en pause **ne suffit pas** à éteindre l'écran tant que le player plein écran reste affiché. **Décidé (D3, §5.8.9)** : **aucun retour automatique** au mini-player à la fin de la minuterie.

**6.3 Position dans le morceau**

| Commande | Fonction | État |
|---|---|---|
| **Reculer de 10 s** | Reculer dans le titre courant, sans descendre avant le début. **Ne pas confondre avec Précédent.** | 🔶 |
| **Barre de progression** | Toucher ou déplacer le curseur pour choisir une position. **Ne change pas volontairement de titre** par un simple déplacement. | 🔶 |
| **Avancer de 10 s** | Avancer sans demander une position au-delà de la durée. La fin de morceau dépend des règles de fin de lecture. | 🔶 |
| **Compteur temps écoulé/durée** | **Affichage**, pas un bouton. Ne pas masquer les commandes pendant une manipulation de la progression. | 🔶 |

**6.4 Commandes du bas** — *cinq emplacements, comme la référence*

| Bouton | Fonction | État |
|---|---|---|
| **Boucle, en bas à gauche — Modes de lecture** | Ouvrir un **panneau** avec deux choix distincts : **aléatoire** activé/désactivé, et **répétition** désactivée / toute la file / un morceau. Montrer l'état actif, notamment « 1 » pour la répétition d'un seul titre. **Panneau plutôt qu'un cycle ambigu.** | 🔶 |
| **Précédent** | Passer au morceau précédent selon l'ordre de lecture, en **ignorant les titres masqués**. **Toujours changer de morceau** — pas de règle cachée de retour au début après quelques secondes. | 🔶 |
| **Lecture/Pause** | Suspendre/reprendre à la position, **sans vider la file**. La pause **ne désactive pas** le maintien d'écran allumé en plein écran. | ✅ |
| **Suivant** | Passer au prochain titre admissible de la file, en respectant l'ordre de lecture et les ajouts prioritaires. **Décidé (D4, §5.8.9)** : au dernier titre → arrêt de la lecture ; tous les suivants masqués → arrêt avec message. | 🔶 |
| **Liste musicale, en bas à droite — File d'attente** | Ouvrir la file **sans arrêter la musique**. Retirer un titre de la file **ne supprime pas** son fichier et **ne le masque pas**. | ✅ |

> **Contrainte validée depuis la fiche Playlists** : **Aléatoire est absent de toutes les playlists intelligentes.** Le panneau de modes ne doit pas réintroduire cette commande dans leur contexte, ni leur appliquer silencieusement un mélange hérité. La répétition, elle, n'est pas supprimée. **Décidé (D5, §5.8.9)** : le mode est attaché à la file ; aléatoire réinitialisé à chaque nouvelle file, répétition conservée ; file mixte = règle de sa source créatrice.

**6.5 Boutons latéraux près de l'aperçu des paroles (page principale)**

| Pictogramme | Affectation | État |
|---|---|---|
| **Document / T** | Ouvrir le panneau **Paroles** : recherche, import/collage, traduction, synchronisation, présentation. | 🔶 (emplacement à confirmer) |
| **Haut-parleur avec pourcentage** | Ouvrir le **volume de lecture** avec **amplification jusqu'à 200 %**. Effet de lecture uniquement : **pas** de réécriture du fichier audio, **pas** de modification des volumes sonnerie/alarme. | ✅ confirmé |

> **Amplification — garde-fous recommandés** 🔶 : démarrer à **100 %**, afficher le **gain choisi**, prévoir une **protection contre l'écrêtage**. Un gain de 200 % peut provoquer saturation ou distorsion ; il **ne garantit pas** un volume perçu deux fois plus fort. À tester sur appareils et sorties audio réelles.

**6.6 Commandes propres à la page paroles**

| Pictogramme | Affectation | État |
|---|---|---|
| **Flèche circulaire** | **Recentrer** les paroles sur la ligne de lecture et reprendre le suivi automatique. **Ne relance pas** le morceau au début. | 🔶 |
| **Curseurs au-dessus de la progression** | Ouvrir les **paramètres des paroles** : recherche multi-API, collage/import, traduction, outils de synchronisation, réglages du texte. Le décalage avance/retard reste accessible ici. | 🔶 |
| **Bouton VO/FR (à la place du T)** | Demander la traduction française si elle manque, puis basculer entre original et traduction sauvegardée. **Une seule langue affichée à la fois**, sans changer de morceau ni de position. | 🔶 (fonction demandée, emplacement à valider) |

> Sans paroles horodatées, **ne pas présenter une estimation comme une synchronisation vérifiée**. Les outils de création de synchronisation sont détaillés dans la fiche Paroles.

**6.7 Indicateurs de page et règles communes**

- **Les deux points** indiquent la page active (principale / paroles). 🔶 Proposition : les rendre **touchables** (zone de contact suffisante) comme alternative aux swipes.
- **L'illustration et les textes ne deviennent pas** d'autres boutons de lecture. En mode immersif, **un appui simple reste réservé au réaffichage des commandes**.
- Les commandes de transport ont **les mêmes fonctions sur les deux pages**.
- Les commandes restent visibles sur la page paroles ; le délai de 7 s ne concerne **que** la page principale.
- 🔶 Tant qu'un panneau de réglages, la file ou une confirmation est **activement utilisé**, ne pas masquer les contrôles au milieu de l'interaction.

#### 5.8.5 Paroles enrichies : recherche, traduction et karaoké

- Un bouton de **recherche** interroge plusieurs API et présente les résultats pour un **choix manuel**, avec l'indication **Synchro** pour les paroles horodatées.
- Sans résultat : proposer une **recherche Web** puis le **collage** de paroles.
- Un bouton **traduit en français** et remplace le texte affiché ; le retour à la VO restaure l'original. **Les deux versions sont conservées.**
- Réutiliser la synchronisation disponible, avec une **distinction impérative entre minutage par ligne et mot à mot**. Une traduction française sur un audio d'une autre langue **ne peut pas** être présentée comme un alignement phonétique exact garanti.
- **Sauvegarder durablement** les paroles choisies, leur traduction et les enrichissements (dont les pochettes) pour les retrouver **hors ligne**. Une parole candidate non choisie **ne remplace pas** automatiquement celle du morceau.
- Le **karaoké mot à mot VO/VF** et la **création automatique de synchronisation** sont des **objectifs conditionnels à étudier et tester**, pas des fonctions réalisées ni une précision garantie.
- **Moteurs retenus** : **ML Kit en local par défaut**, **Azure Translator standard F0 uniquement sur demande explicite**, sans bascule automatique.

#### 5.8.6 File d'attente — inspirée **uniquement de Namida**

> **Décision de source :** la file d'attente suit **exclusivement** le modèle de **Namida**. La fiche GagMusic (`03-player-et-mini-player.md`, section 8) n'est **plus** la référence pour cette partie — ses règles de constitution depuis les playlists restent valables ailleurs (§5.5), mais **la file elle-même se comporte comme celle de Namida**.
> **Analysé dans le code Namida :** `current_queue_page.dart`, `queue_controller.dart`, `player_controller.dart` (`removeFromQueueWithUndo`, `moveItemsToNext`, `moveItemsToLast`), `custom_widgets.dart` (`QueueUtilsRow`, `RepeatModeIconButton`), `track_tile.dart` (poignée de réordonnancement), `queue_tile.dart`. **Idées copiées, aucun code.**

##### 5.8.6.1 Écran de la file — structure Namida

```
┌───────────────────────────────────────┐
│ File d'attente                        │  ← titre, gras
│ 12/48 • ⏱ 1 h 12 min                  │  ← position + temps restant
│                    🔍  🧹  ⊕  ⤓  🔀  │  ← rangée d'utilitaires
├───────────────────────────────────────┤
│ ▶  Titre en cours              3:42  ≡│  ← surligné, poignée ≡
│    Artiste • Album             ⋮     │
├───────────────────────────────────────┤
│ 2  Titre à venir               4:05  ≡│
│    Artiste                     ⋮     │
├───────────────────────────────────────┤
│ 3  Titre déjà joué             3:18  ≡│  ← atténué (30 %)
│    Artiste                     ⋮     │
└───────────────────────────────────────┘
```

**En-tête (2 lignes)** — repris de `QueueChipHeaderRow` :

| Élément | Contenu |
|---|---|
| **Titre** | « File d'attente » en `NText.medium` |
| **Sous-titre** | `{index+1}/{total} • ⏱ {durée restante}` — Namida affiche le temps **restant** (`currentQueue.skip(currentIndex)`), pas la durée totale |
| **Icône ⏱** | Petite icône horloge de 8 px devant la durée |

**Rangée d'utilitaires** (`QueueUtilsRow`, alignée à droite) :

| Icône | Action Namida | Rôle |
|---|---|---|
| **🔍 Recherche** | `QueueSearchBox` | Filtrer la file en direct (sans la modifier) |
| **🧹 Balai** | *Retirer* → sous-menu | **4 options** : *Doublons*, *Précédents*, *Suivants*, *Tout sauf le titre actuel* — chacune affiche un snackbar « X retirés » |
| **⊕ Ajouter** | `TracksAddOnTap().onAddTracksTap()` | Ouvre la sélection de titres pour **ajouter à la file** |
| **⤓ Sauter** | `queueFollower.animateToCurrentItem` | **Bouton flottant** qui apparaît après 1,2 s de défilement, avec une flèche qui change de sens selon la position (haut/bas) — revient au titre en cours |
| **🔀 Mélanger** | `_QueueShuffleButton` | Mélange la file |

##### 5.8.6.2 Tuiles de la file — comportement Namida

**Apparence** (identique à la Bibliothèque, `track_tile.dart`) :

- **Pochette** à gauche, **titre** et **artiste • album**, **durée**, **cœur Favori**, **menu ⋮** et **poignée ≡** à droite.
- La **poignée ≡** n'apparaît que dans la file (`displayRightDragHandler: true`).
- **Titre déjà joué** → opacité **30 %** (`fadeOpacity: isPlayed ? 0.3 : 0.0`). C'est **spécifique à Namida** et très lisible : on voit d'un coup d'œil ce qui est passé.
- **Titre en cours** → surligné et coloré.

**Interactions :**

| Geste | Action |
|---|---|
| **Toucher la tuile** | **Sauter** à ce titre immédiatement (`playQueueItem(i)`) |
| **Glisser la poignée ≡** | **Réordonner** (poignée dédiée, pas de réordonnancement par appui long) |
| **Balayer vers la gauche** | **Retirer de la file** avec **Annuler** dans un snackbar (`removeFromQueueWithUndo`) |
| **Balayer vers la droite** | *(Namida : pas d'action dédiée)* — on garde cette asymétrie |
| **Toucher ⋮** | Menu du morceau (le même que partout ailleurs) |
| **Toucher le cœur** | Basculer le favori |

> **Point clé Namida :** un **verrou de modification** (`invokeQueueModifyLock`) s'active pendant le balayage pour éviter que la lecture ne change de piste au milieu du geste. Le retrait est **annulable** via snackbar.

##### 5.8.6.3 Menu des modes de lecture — panneau, pas un cycle

Namida a **abandonné le cycle** sur le bouton répétition : il ouvre un **panneau** (`RepeatModeIconButton._popupChildren`) qui liste les `PlayerRepeatMode` avec une **coche sur le mode actif**. Les modes sont :

| Mode | Comportement |
|---|---|
| **Aucun** | La lecture s'arrête à la fin de la file |
| **Répéter la file** | Retour au premier titre admissible |
| **Répéter un seul titre** | Le titre courant se relance à 0:00 |

> Ce panneau est **déjà ce que nous avions retenu** en §5.8.4 (« panneau plutôt qu'un cycle ambigu »). **Namida confirme ce choix** — il l'a fait pour la même raison.

**Aléatoire :** bouton séparé à côté de la répétition, pas dans le panneau. ⚠️ Contrainte conservée : **absent des playlists intelligentes** (§5.5, règle validée de GagMusic).

##### 5.8.6.4 Opérations de déplacement (`moveItemsToNext` / `moveItemsToLast`)

Namida expose **deux opérations de déplacement en masse** utilisées après une sélection multiple :

| Opération | Effet |
|---|---|
| **Déplacer après le titre actuel** | Les titres sélectionnés sont insérés juste après le titre en cours, dans leur ordre |
| **Déplacer à la fin** | Les titres sélectionnés vont en fin de file |

**Détail d'implémentation important** (logique de `partyMoveOf`, réutilisable telle quelle) : les éléments **déjà à la bonne place sont ignorés**. L'algorithme calcule le plus petit ensemble de déplacements nécessaires :

- Pour *à la fin* : si les derniers éléments sélectionnés sont déjà les derniers de la file, ils sont retirés du lot et `afterIndex` recule.
- Pour *après l'actuel* : si les premiers éléments sélectionnés sont déjà juste après le titre actuel, ils sont retirés du lot et `afterIndex` avance.

→ Résultat : **pas de « saut » visuel inutile**, l'animation est minimale. 🔶 À reprendre comme principe.

##### 5.8.6.5 Ce que la file Namida apporte de plus que la version GagMusic

| Apport Namida | Intérêt pour GagMusic |
|---|---|
| **Compteur `N/total` + durée restante** | Bien plus utile que le seul nombre de titres |
| **Titres déjà joués à 30 % d'opacité** | On lit la file « comme un historique » d'un coup d'œil |
| **Bouton flottant « sauter au titre en cours »** | Indispensable sur une file de 300 titres |
| **4 options de nettoyage** (doublons, précédents, suivants, tout sauf l'actuel) | Gestion concrète d'une file qui a vécu |
| **Retrait avec Annuler** | Sécurisant, sans boîte de dialogue |
| **Recherche dans la file** | Retrouver un titre dans une longue file |
| **Déplacement en masse optimisé** | Pas de saut inutile |
| **Panneau des modes avec coche** | Pas d'ambiguïté sur l'état actif |

⚠️ **Ce qui ne rentre PAS dans GagMusic (spécifique Namida) :** file mixte local/YouTube, verrou de modification lié à la Listening Party, bouton `PartyController` dans l'en-tête, sous-menu playlist séparé pour les vidéos.

##### 5.8.6.6 Décisions à prendre

| # | Question | Proposition |
|---|---|---|
| F1 | Le swipe **droit** sur une tuile de file fait-il quelque chose ? | 🔶 **Rien** — on garde l'asymétrie Namida (seul le gauche retire) |
| F2 | Garde-t-on les **4 options de nettoyage** ? | 🔶 **Oui, les 4** — utiles et peu coûteuses |
| F3 | **Recherche dans la file** au MVP ou en V1 ? | 🔶 **MVP** — c'est un filtre d'affichage, pas une fonctionnalité lourde |
| F4 | Les **titres déjà joués à 30 %** ou **masqués** ? | 🔶 **30 %** comme Namida — l'historique reste consultable |
| F5 | Le bouton ⤓ **flottant** apparaît après 1,2 s ou reste **toujours visible** dans la rangée ? | 🔶 **Toujours visible** dans la rangée (plus simple, même effet) |
| F6 | Peut-on **réordonner un titre déjà joué** ? | 🔶 **Oui** — la position se met à jour, sans relancer la lecture |

##### 5.8.6.7 Critères d'acceptation (File d'attente)

1. L'en-tête affiche « File d'attente », puis **`N/total` et la durée restante**.
2. La rangée d'utilitaires contient **recherche, nettoyage (4 options), ajout, saut, mélange**.
3. Le titre en cours est **surligné** ; les titres **déjà joués sont à 30 %** d'opacité.
4. **Toucher une tuile** saute immédiatement à ce titre.
5. **Glisser la poignée ≡** réordonne ; l'appui long **ne** réordonne **pas**.
6. **Balayer vers la gauche** retire avec **snackbar Annuler** ; vers la droite, **rien** ne se passe.
7. Le retrait est **annulable** et **ne modifie aucun fichier**.
8. Les **4 nettoyages** fonctionnent et affichent le nombre d'éléments retirés.
9. Le **bouton saut** ramène au titre en cours depuis n'importe quelle position.
10. Le **panneau des modes** affiche les **3 modes** avec une **coche** sur l'actif.
11. **Déplacer après l'actuel / à la fin** ignorent les titres déjà à la bonne place.
12. La file se met à jour **en temps réel** : un morceau retiré disparaît de l'affichage sans relancer la lecture.

#### 5.8.7 Continuité d'écoute 🔶

- Lecture locale **en arrière-plan** et **écran éteint**.
- Commandes multimédias dans la **notification Android** et sur l'**écran verrouillé**.
- Prise en charge des **commandes compatibles du casque**.
- **Pause au débranchement** de la sortie audio et gestion des **interruptions système**.
- **Décidé (D7, §5.8.9)** : on restaure **titre, position exacte, file complète, répétition et aléatoire**, et on ouvre **sur l'Accueil, en pause, mini-player visible**. Jamais de lecture automatique, jamais d'ouverture forcée du player.

#### 5.8.8 Thèmes Nova (habillage transversal)

- Le **système de quinze thèmes** (+ option personnalisée) transforme **mini-player, player et paroles** dans l'univers choisi. Il **ne réintroduit pas** les boutons T-shirt/Cool et **ne change** ni gestes, ni file, ni délai de 7 secondes, ni maintien d'écran.
- **L'illustration dominante reste acquise** ; composition avec fonds/effets et détails des composants 🔶 à maquetter.
- Correspondance de couleurs proposée : fond/illustration = voile dérivé de `background`, textes = `text` / `textSecondary`, progression et commandes actives = `primary`, halo et tête de barre = `glow` / `accent`.
- En thème clair (Pink Y2K, Cloud Nine), le voile devient clair et le contraste est calculé automatiquement.
- **Décidé (D8, §5.8.9)** : hauteur **64 dp**, **pleine largeur sans effet flottant**, rayon **du thème** en haut, fond `surface` + `primary` 8 %, pochette 44 dp, liseré 2 dp, typographies du thème.

#### 5.8.9 Arbitrages tranchés — décisions du 27 novembre 2026 ✅

> Les **8 questions ouvertes** de la fiche player sont tranchées ci-dessous. Chaque décision remplace le ❓ correspondant dans le corps de la fiche. Ces choix sont **retenus** : ils ne sont plus à rediscuter, sauf si un test de prototype les contredit.

---

**D1 — Gestes du mini-player : que faire de la fermeture, la suppression et l'appui long ?**

| Question | Décision |
|---|---|
| Appui long sur le mini-player | **❌ Aucun appui long.** Le mini-player n'ouvre **aucun menu** — il n'a que 2 boutons, et les menus sont dans le player complet. |
| Glisser vers le bas | **Aucun effet.** Le mini-player n'a **pas** d'état réduit ni de « pastille » : il n'y a rien à réduire en dessous. |
| Bouton de fermeture (✕) | **❌ Aucun bouton ✕** dans le mini-player. Pour arrêter la musique, on ouvre le player complet et on utilise le menu ⋮ → *Arrêter la lecture* (qui **garde le morceau chargé en pause**, voir D7). Le mini-player reste donc visible, en pause. |
| Suppression par balayage | **❌ Aucune suppression.** Retirer un morceau de la file se fait **dans la file**, pas dans le mini-player. |

**Justification :** le mini-player est une **barre d'information et de transport**, pas un panneau de gestion. Chaque action destructrice ou de gestion doit demander un geste délibéré dans le player complet. C'est aussi ce qui évite les faux gestes quand on fait défiler une liste sous la barre.

---

**D2 — Visualisation audio du mode immersif : quel type choisir ?**

**Décision : une onde de forme (waveform) réactive simplifiée, à barres verticales.** Pas de spectre de fréquences, pas de particules.

| Caractéristique | Choix |
|---|---|
| **Type** | **Barres verticales** (30 à 48 barres) alignées en bas, de hauteurs variables |
| **Source des données** | **Amplitude du fichier** lue en tâche de fond (pré-calculée et mise en cache par morceau), animée avec une **pulsation douce** — pas d'analyse temps réel du flux audio |
| **Couleurs** | Dégradé `primary` → `accent` du thème, avec halo `glow` |
| **Mouvement** | Pulsation synchronisée sur l'amplitude, jamais plus de 2 px d'amplitude de mouvement (respecte la réduction des animations) |
| **En pause** | Barres **figées** à leur dernière amplitude, pas d'animation |
| **Si l'amplitude n'est pas encore calculée** | **Aucune visualisation** — on n'invente pas une fausse animation (pas de barres aléatoires) |
| **Réduction des animations Android** | Barres statiques à la position moyenne |

**Justification :** l'onde est bien plus légère qu'un spectre FFT (pas d'analyse audio temps réel, pas de batterie), elle se précalcule une fois par morceau, et elle est visuellement cohérente avec la capture de référence. Le spectre tombe dans le « plus tard » (V2).

**⚠️ Limite honnête (voir annexe sur le vocabulaire) :** en **Kotlin/Compose**, tout est déjà « natif » au sens *plateforme*. Calculer l'amplitude est donc **plus simple qu'en Flutter** : on lit le fichier audio avec `MediaExtractor` + `MediaCodec` (bibliothèque standard Android), on calcule les valeurs RMS, on les stocke, et Compose dessine les barres. **Aucune bibliothèque C++ (FFmpeg) ni JNI n'est nécessaire.**

Le seul vrai coût est le **temps de calcul** : décoder entièrement un fichier de 4 minutes pour en extraire l'amplitude peut prendre quelques secondes. La parade prévue est de le faire **en tâche de fond, une fois par morceau**, et de **mettre en cache** le résultat.

Si cela s'avère malgré tout trop coûteux pour le MVP, **le mode immersif fonctionne sans visualisation** (illustration + titre + aperçu paroles). La visualisation est un **agrément**, pas une condition de livraison.

---

**D3 — Minuterie : faut-il revenir automatiquement au mini-player à la fin ?**

**Décision : ❌ Non, aucun retour automatique.** À la fin de la minuterie :

- La musique se **met en pause** ;
- Le player **reste affiché** tel quel (page courante, commandes dans l'état où elles étaient) ;
- L'**écran reste maintenu allumé** tant que le player plein écran est au premier plan — c'est la règle validée §5.8.3 qui **prime** ;
- L'utilisateur réduit lui-même s'il le souhaite.

**Prolongement cohérent :** la minuterie **n'éteint pas l'écran** et **ne ferme pas l'app**. Elle ne fait que suspendre la lecture. C'est un minuteur de lecture, pas un minuteur de veille système.

---

**D4 — Suivant : que se passe-t-il en début et en fin de file ?**

**Décision : comportements explicites, sans magie.**

| Situation | Comportement de **Suivant** | Comportement de **Précédent** |
|---|---|---|
| Milieu de file | Titre suivant admissible | Titre précédent (**toujours** changer de morceau, jamais de retour au début) |
| **Dernier titre de la file** | **Arrêt de la lecture** à la fin du morceau, position figée à la fin. Le morceau **reste chargé**, la file **reste intacte**. Aucun retour au premier titre. | Titre précédent |
| **Premier titre de la file** | Titre suivant | **Reste sur le premier titre et le relance depuis 0:00** (comportement attendu, non « magique ») |
| Titres masqués | **Ignorés** : on saute au prochain admissible | **Ignorés** : on saute au précédent admissible |

**Répétition et fin de file** (cohérence avec le panneau des modes) :

| Mode répétition | Au dernier titre |
|---|---|
| **Désactivée** | Arrêt de la lecture (voir ci-dessus) |
| **Répéter toute la file** | Retour au **premier titre admissible** de la file |
| **Répéter un morceau** | Le titre courant se relance à 0:00 |

**Si tous les titres restants sont masqués :** arrêt de la lecture, avec un message discret « Plus aucun titre disponible ». **Jamais** de lecture d'un morceau masqué.

---

**D5 — Files mixtes et mémorisation des modes entre sources**

**Décision : le mode de lecture est attaché à la file, pas à l'app — et il est réinitialisé quand la source change de nature.**

| Cas | Règle |
|---|---|
| File issue d'une **playlist intelligente** | **Aléatoire indisponible** — la commande est **absente** du panneau des modes, pas grisée. La répétition reste disponible. |
| File issue d'une **classique / album / artiste / bibliothèque** | Aléatoire disponible et **mémorisé** pour cette session |
| **« Lire ensuite » ajoute des titres** à une file issue d'une intelligente | La file **reste** une file d'intelligente : **Aléatoire reste absent**. Le bloc ajouté est lu **dans son ordre**, après le titre actif. |
| **Changement de source** (nouvelle file) | Le mode **aléatoire est réinitialisé à « désactivé »** par défaut. La **répétition est conservée** d'une file à l'autre (c'est une préférence d'écoute, pas une propriété de la source). |
| File **mixte** (titres de plusieurs sources) | Elle est traitée selon **la source qui l'a créée**. Si cette source est une intelligente → Aléatoire reste absent. |
| Mémorisation entre lancements de l'app | **Aucune** : au redémarrage, aléatoire désactivé et répétition désactivée (sauf reprise de la file de la session précédente, voir D7) |

**Justification :** ta règle validée « **aucune commande Aléatoire sur une intelligente, sans exception** » (§5.8.4 et fiche Playlists) interdit tout mélange silencieux. Réinitialiser l'aléatoire à chaque nouvelle file évite qu'un mode hérité d'une source classique contamine une intelligente — c'est le scénario dangereux que ta fiche signalait.

---

**D6 — Réorganisation manuelle, aléatoire, répétition et doublons**

**Décision : trois règles simples, appliquées dans cet ordre de priorité.**

**Ordre de priorité absolu :** `Lire ensuite` > réorganisation manuelle > aléatoire.

| Situation | Règle |
|---|---|
| **Lire ensuite** pendant que l'aléatoire est actif | Le bloc `Lire ensuite` est **toujours inséré juste après le titre actif**, même en aléatoire — la priorité de Lire ensuite **prime** sur l'aléatoire (déjà validé §5.8.6) |
| **Réorganiser par poignée** pendant que l'aléatoire est actif | **La réorganisation remet l'aléatoire à l'ordre manuel** : réorganiser signifie explicitement « je veux cet ordre ». Un bandeau discret « Ordre manuel rétabli » le signale. |
| **Activer l'aléatoire** après une réorganisation | Le mélange porte sur la file **telle que réorganisée** ; la réorganisation manuelle n'est **pas** effacée |
| **Occurrences multiples du même fichier dans la file** | Conservées telles quelles (une file accepte les doublons). **Sauf** si un `Lire ensuite` réintroduit un fichier déjà présent **à venir** → ses occurrences à venir sont **déplacées** à la nouvelle place (règle validée §5.8.6). |
| **Répétition « un morceau » + aléatoire** | Aléatoire **suspendu** : on relance le même titre en boucle. Le panneau des modes affiche cet état combiné. |
| **Répétition « toute la file » + aléatoire** | À la fin, on **remélange** la file puis on repart du début du nouveau mélange |

---

**D7 — Reprise au redémarrage : que conserve-t-on exactement ?**

**Décision : on restaure tout, mais TOUJOURS en pause.**

| Élément | Restauré ? |
|---|---|
| **Titre actif** | ✅ Oui |
| **Position exacte** dans le titre | ✅ Oui |
| **File d'attente complète** (ordre, doublons, titre actif) | ✅ Oui |
| **Mode répétition** | ✅ Oui |
| **Mode aléatoire** | ✅ Oui (état de la file restaurée — cohérent avec D5 : pas de réinitialisation pour une file reprise) |
| **Lecture lancée automatiquement** | ❌ **Jamais.** L'app s'ouvre **en pause**, mini-player visible avec le titre prêt |
| **Player plein écran ouvert** | ❌ Non — on revient sur l'**onglet Accueil** avec le mini-player. Pas d'ouverture forcée du player. |
| **Titre de moins de 60 s ou masqué depuis** | ❌ **Exclu** de la file restaurée (règle du filtre global) |
| **Fichier devenu inaccessible** | Conservé dans la file avec un marqueur « indisponible » ; au moment de le lire, on passe au suivant admissible et on prévient l'utilisateur |

**Justification :** restaurer **en pause** est le seul comportement sûr — une app qui lance de la musique toute seule au démarrage est une nuisance (et un problème si le téléphone est en réunion). C'est aussi exactement ce que ta fiche GagMusic proposait.

---

**D8 — Habillage du mini-player : dimensions, arrondis, effet flottant, thème**

**Décision : barre pleine largeur collée à la navigation, sans effet flottant, teintée par le thème.**

| Caractéristique | Choix |
|---|---|
| **Hauteur** | **64 dp** (zone tactile confortable, > 48 dp) |
| **Largeur** | **Pleine largeur**, collée aux bords et posée **directement au-dessus de la barre d'onglets** |
| **Effet flottant** | ❌ **Aucun.** Pas de marge latérale, pas d'ombre flottante, pas de carte détachée. Rien ne recouvre le contenu. |
| **Arrondis** | **0 dp** en bas (collé à la navigation) et **rayon du thème en haut** (donc 0 pour Villain Era, 28 pour Pink Y2K…) |
| **Fond** | `surface` du thème, avec `primary` à **8 %** d'opacité |
| **Pochette** | **44×44 dp**, coins arrondis **suivant le rayon du thème** (borné entre 6 et 14 dp) |
| **Barre de progression** | **2 dp** en haut, `primary`, informative seulement (pas de glissement) |
| **Texte** | `text` pour le titre, `textSecondary` pour l'artiste — adaptation clair/sombre automatique |
| **Typographies** | Celles du **thème actif** (Orbitron pour Cyber Nova, Comfortaa pour Cloud Nine…) — pas de police imposée |
| **Séparateur** | Filet de **1 dp** en haut, `text` à 8 % d'opacité, uniquement en thème clair |
| **Boutons** | Icônes **24 dp** (Lecture/Pause) et **22 dp** (Suivant), `text` ; la pochette et la zone texte sont les seules zones qui ouvrent le player |

**Décision sur les rayons :** le mini-player **suit le rayon du thème** plutôt qu'un arrondi uniforme. C'est cohérent avec ta règle transversale (§5.8.8) : « les cartes suivent les rayons/formes du thème, y compris 0 dp ou angles coupés ». Un mini-player à 0 dp en Villain Era et à 28 dp en Pink Y2K, c'est le même composant dans deux univers.

---

#### 5.8.10 Questions restantes du player

Après ces 8 décisions, il ne reste **aucune question ouverte bloquante** sur le player. Restent seulement des **points de vérification technique** (pas des choix de conception) :

| Point | Nature | Quand |
|---|---|---|
| **Extraction d'amplitude pour la visualisation** | Calcul par `MediaExtractor` + `MediaCodec` (API Android standard, pas de FFmpeg) ; à mesurer en temps de calcul. Si trop coûteux, mode immersif sans visualisation (D2) | Pendant le prototype |
| **Amplification 200 % : distorsion réelle** | À tester sur appareils et sorties audio réelles | Pendant le prototype |
| **Faisabilité de l'alignement mot à mot (karaoké)** | Objectif conditionnel, non garanti | V1+ |
| **API de paroles** | Dépend des accès/droits de chaque fournisseur | V1 |
| **Fondu/crossfade et gapless** | Non tranché — hors périmètre joueur MVP | V1 |

#### 5.8.11 Critères d'acceptation (Player & Mini-player)

1. Le mini-player apparaît dès qu'un morceau est chargé, au-dessus de la navigation, et **disparaît complètement** sans morceau chargé.
2. Le mini-player **n'existe pas** quand le player plein écran est ouvert (pas de double commande).
3. Toucher la pochette ou la zone titre ouvre le player **en page principale avec commandes visibles**.
4. Toucher Lecture/Pause ou Suivant dans le mini-player **exécute seulement la commande** sans ouvrir le player.
5. Swipe ↑ ouvre le player ; swipe ← / → change de morceau **sans ouvrir** le player.
6. Sur la page principale, **7 s sans interaction** masquent les commandes **sans interrompre la lecture**.
7. En mode immersif, **un appui simple** réaffiche les commandes ; **swipe ↑ = précédent**, **swipe ↓ = suivant**, et on **reste** en immersif.
8. Swipe → ouvre la page paroles ; swipe ← revient à la page principale avec commandes visibles ; sur la page paroles, les commandes **restent visibles** au-delà de 7 s.
9. Les **deux points** indiquent la page active.
10. L'écran **ne se met pas en veille** tant que le player plein écran est au premier plan, y compris en pause ; le maintien **cesse** au retour au mini-player ou en arrière-plan.
11. Les cinq commandes du bas (Modes, Précédent, Lecture/Pause, Suivant, File) fonctionnent ; la file s'ouvre **sans arrêter** la musique.
12. Reculer/avancer de 10 s fonctionne et **ne se confond pas** avec Précédent/Suivant.
13. « Lire ensuite » insère **après le titre en cours**, avant les demandes antérieures ; sans morceau chargé, prépare la file **en pause**.
14. Supprimer la playlist source **arrête la lecture et vide la file**, sans supprimer aucun fichier audio.
15. Le player et le mini-player se recolorent instantanément au changement de thème Nova, **y compris en thème clair**.

**Critères issus des arbitrages tranchés (§5.8.9) :**

16. Un **appui long** sur le mini-player **n'ouvre aucun menu** ; le mini-player **n'a aucun bouton ✕** ; un swipe vers le bas sur le mini-player **ne produit aucun effet** (D1).
17. En mode immersif, si l'amplitude est disponible, la **visualisation en barres verticales** s'affiche et pulse ; en pause elle est **figée**. Si l'amplitude n'est pas disponible, **aucune visualisation** n'est affichée — **jamais de barres aléatoires** (D2).
18. À la fin de la **minuterie**, la musique se met en pause, le **player reste affiché** et l'écran **reste maintenu allumé** ; **aucun retour automatique** au mini-player (D3).
19. Au **dernier titre** de la file, **Suivant** arrête la lecture sans vider la file ; au **premier titre**, **Précédent** relance le titre à 0:00 ; les titres **masqués sont ignorés** ; si tous les suivants sont masqués, la lecture **s'arrête avec un message** (D4).
20. Sur une file issue d'une **playlist intelligente**, la commande **Aléatoire est absente** du panneau des modes, y compris après plusieurs `Lire ensuite`. Un **changement de source réinitialise l'aléatoire** ; la **répétition est conservée** (D5).
21. **Réorganiser la file par poignée remet l'ordre manuel** et affiche « Ordre manuel rétabli » ; les **occurrences à venir** d'un fichier réintroduit par `Lire ensuite` sont **déplacées** à la nouvelle place (D6).
22. Au redémarrage, GagMusic ouvre sur l'**Accueil, en pause**, avec **titre, position exacte, file complète, répétition et aléatoire** restaurés — **sans jamais lancer de musique** ni ouvrir le player (D7).
23. Le mini-player mesure **64 dp de haut**, occupe la **pleine largeur sans effet flottant**, et son **rayon supérieur suit le thème** actif (0 dp pour Villain Era, 28 dp pour Pink Y2K) (D8).

---

## 6. Design et thèmes (NovaStat)

### 6.1 Source des thèmes

Les thèmes sont repris de **NovaStat** (`ThemeEngine.kt` / `GagThemes`), projet Android Kotlin de l'auteur. Chaque thème définit 8 couleurs :

`primary`, `secondary`, `glow`, `background`, `surface`, `text`, `textSecondary`, `accent`.

### 6.2 Les 15 thèmes

| # | Thème | Emoji | primary | secondary | glow | background | surface | text | textSecondary | accent |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | **Cyber Nova** *(défaut)* | 🌌 | `#FF006E` | `#00B4FF` | `#BD00FF` | `#050510` | `#0D0D2B` | `#F0F0FF` | `#A0A0C0` | `#00FFF0` |
| 2 | Neon Disco | 🟣 | `#9B00FF` | `#FFD700` | `#FF69B4` | `#0A0010` | `#1A0030` | `#E8E8FF` | `#B0A0C0` | `#C0C0C0` |
| 3 | Villain Era | 🖤 | `#CC0000` | `#4A4A4A` | `#8B0000` | `#080808` | `#111111` | `#EEEEEE` | `#888888` | `#FF0000` |
| 4 | Slay Queen | 👑 | `#FFD700` | `#FF1493` | `#FFA500` | `#0A0A0A` | `#1A1500` | `#FFFFFF` | `#D4AF37` | `#B76E79` |
| 5 | Pink Y2K | 🍭 | `#FF69B4` | `#87CEEB` | `#FF1493` | `#FFF0F5` | `#FFE4E1` | `#8B0045` | `#C06080` | `#DA70D6` |
| 6 | Velvet Stage | 🎭 | `#8B0000` | `#722F37` | `#CFB53B` | `#0C0008` | `#1A0010` | `#FFF8DC` | `#D4AF37` | `#FFD700` |
| 7 | Pink Venom | 🖤 | `#FF0080` | `#FF0030` | `#FF69B4` | `#000000` | `#0D0008` | `#FFFFFF` | `#FFB6C1` | `#FF007F` |
| 8 | Cloud Nine | ☁️ | `#FFB6C1` | `#E6E6FA` | `#FFC0CB` | `#FAFAFA` | `#FFF5F7` | `#555555` | `#9090A0` | `#C8A2C8` |
| 9 | Solara | ☀️ | `#FF6B35` | `#C4622D` | `#FFA500` | `#1A0A00` | `#2D1200` | `#FFF3E0` | `#D4A056` | `#FFD700` |
| 10 | Chaos Born | 🦋 | `#C0C0C0` | `#1A1A1A` | `#E8E8E8` | `#050505` | `#111111` | `#F0F0F0` | `#909090` | `#DFDFDF` |
| 11 | Survivor | 🌈 | `#FF69B4` | `#8B00FF` | `#FF8C00` | `#080808` | `#111111` | `#FFFFFF` | `#AAAAAA` | `#00C800` |
| 12 | Rainbow Pop | 🌈 | `#FF4DA6` | `#4D79FF` | `#9B4DFF` | `#0A0010` | `#100020` | `#FFFFFF` | `#FFB3D9` | `#FFD700` |
| 13 | Pop Revolution | 🎤 | `#4A90D9` | `#FF6B9D` | `#00BFFF` | `#050A1A` | `#0A1428` | `#FFFFFF` | `#A0C4FF` | `#F0F8FF` |
| 14 | African Confessions | 🌍 | `#C4622D` | `#2D5A27` | `#D4A017` | `#120800` | `#1E0E00` | `#FFF3E0` | `#C4922D` | `#FFB347` |
| 15 | Bad Angel | 😇 | `#CC0033` | `#FFFFFF` | `#FF3366` | `#080808` | `#141414` | `#FFFFFF` | `#AAAAAA` | `#FF0044` |

### 6.3 Règles d'utilisation

- **Thème par défaut :** Cyber Nova (sombre, néon rose/bleu/violet).
- **Thèmes clairs :** Pink Y2K et Cloud Nine ont un fond clair — l'interface doit s'adapter (texte sombre sur fond clair).
- **Sélecteur de thème** dans les Paramètres, avec aperçu des couleurs.
- **Choix sauvegardé** sur l'appareil (préférences locales).
- **Couleurs dynamiques (option V1) :** teinter certains éléments à partir de la pochette du titre en cours, en plus du thème choisi.

---

## 7. Architecture technique proposée

> ⚠️ **Décision à valider :** Flutter (recommandé) ou Kotlin natif (Jetpack Compose) ?

| Critère | Flutter (Dart) — recommandé | Kotlin natif (Compose) |
|---|---|---|
| Lien avec Namida | Même technologie que Namida (inspiration directe) | Technologie de NovaStat |
| Réutilisation des thèmes | Les palettes hex sont portables telles quelles | Réutilisation quasi directe du code NovaStat |
| Multiplateforme future | Oui (iOS, desktop, web) sans réécrire | Non, Android uniquement |
| Lecture audio | Librairies matures (`just_audio`, `media_kit`, `audio_service`) | ExoPlayer / Media3 natif |
| Environnement de dev | Flutter SDK + Android Studio | Android Studio uniquement |

**Recommandation : Flutter**, car GagMusic est "basé sur Namida" (idées) et Flutter garde la porte ouverte à d'autres plateformes. Les thèmes NovaStat sont de simples couleurs hex : ils se portent en quelques lignes.

### 7.1 Structure envisagée (Flutter)

```
lib/
  main.dart
  core/
    theme/        # GagTheme : les 15 thèmes Nova (hex), moteur de thème
    router/       # navigation
  data/
    db/           # base locale (playlists, favoris, historique)
    library/      # scan et lecture des tags audio
  audio/
    player/       # moteur de lecture, file d'attente
  ui/
    home/  tracks/  albums/  artists/  playlists/
    search/  player/  settings/
```

### 7.2 Librairies candidates (à valider)

- Lecture audio : `just_audio` ou `media_kit` (comme Namida)
- Service en arrière-plan + notifications : `audio_service`
- Accès aux fichiers audio : `on_audio_query` / `permission_handler`
- Tags audio : `taglib` / `flutter_media_metadata`
- Base locale : `sqflite` ou `drift`
- Préférences : `shared_preferences`

### 7.3 Permissions Android

- `READ_MEDIA_AUDIO` (Android 13+) / `READ_EXTERNAL_STORAGE` (versions antérieures)
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (lecture en arrière-plan)
- `POST_NOTIFICATIONS` (Android 13+, notification de lecture)

---

## 8. Données et confidentialité

- **Aucun compte**, aucune donnée envoyée sur un serveur (MVP).
- Musique, pochettes, playlists, favoris, historique et thème : **stockés localement**.
- Les fonctionnalités en ligne éventuelles (paroles, radio, onglet YouTube — §5.7) feront l'objet d'une discussion dédiée. **Règle de base :** l'onglet YouTube n'envoie à YouTube que ce qui est nécessaire à la recherche/lecture, et **aucune donnée personnelle** (historique local, bibliothèque) ne quitte l'appareil.

---

## 9. Hors scope (MVP)

- Pas de copie de code Namida (voir §2).
- Pas de compte utilisateur ni de cloud.
- Pas de **lecture YouTube intégrée** ni de téléchargement dans le MVP (l'onglet YouTube existe dans la navigation mais reste à spécifier — §5.7). Pas de radio, pas de multi-bibliothèques dans le MVP.
- Pas de publication Play Store dans un premier temps (APK de test).

---

## 10. Critères d'acceptation du MVP

Le MVP est considéré comme terminé quand :

1. L'app s'installe sur Android et scanne la musique locale.
2. On peut lire un titre, mettre en pause, passer au suivant/précédent, chercher dans le titre.
3. La lecture continue en arrière-plan avec notification contrôlable.
4. Les 7 onglets fonctionnent (Accueil §5.1 et Bibliothèque §5.2 spécifiés ; les autres onglets seront spécifiés un par un).
5. Les 15 thèmes Nova sont sélectionnables et le choix est conservé.
6. La file d'attente et la position sont restaurées après fermeture.
7. Aucun code, asset ou nom provenant de Namida n'est présent dans le projet.

---

## 11. Questions ouvertes — à valider ensemble

0. 🔴 **DÉCISION PRIORITAIRE — GagMusic (voir §0) :** continuer GagMusic (option A), le renommer en GagMusic (option B), ou repartir en Flutter (option C) ?
1. ~~7ᵉ onglet~~ → **tranché : YouTube**. Reste à décider *comment* l'implémenter (lecture intégrée vs intégration légère) — §5.7.
2. **Fonctionnalités détaillées :** valider la liste MVP / V1 / plus tard (§4), en particulier YouTube (CGU) et radio.
3. **Technologie :** Flutter (recommandé) ou Kotlin natif ?
4. **Nom de package Android :** par exemple `com.gagmusic.app` — à confirmer.
5. **Icône et nom d'affichage :** créer une icône GagMusic originale (à concevoir).
6. **Paroles :** fichier local uniquement, ou récupération en ligne ?
7. **Widget Android :** inclus dans le MVP ou reporté en V1 ?
8. **Accueil :** valider les 6 sections proposées (§5.1.3) — en garder, en ajouter, en retirer ?
9. **Bibliothèque :** valider les 10 critères de tri (§5.2.4), les 6 puces de filtre (§5.2.6) et la sélection par glisser (§5.2.8) ?
10. ~~**Player :** trancher les ❓~~ → **fait le 27 nov. 2026** : les **8 décisions** sont dans §5.8.9 (D1 à D8). Restent seulement les points de vérification technique (§5.8.10).

---

## Annexe A — Références

- **Namida** (inspiration fonctionnelle uniquement ; **source unique de la file d'attente §5.8.6**) : https://github.com/namidaco/namida — lecteur musique & vidéo Flutter avec support YouTube. *Licence EULA restrictive : aucun code repris.*
- **NovaStat** (source des thèmes) : https://github.com/gagaladie08-pixel/NovaStat — app Android Kotlin de l'auteur, fichier `ThemeEngine.kt` (15 thèmes).
- **namida-nova** (fork de référence, non utilisé pour le code) : https://github.com/gagaladie08-pixel/namida-nova
- **Captures de référence du player** : `docs/references/gagmusic-player/` (page principale, mode immersif, page paroles)
- **GagMusic** (application déjà existante, même concept — voir §0) : branches `GagMusic-*` du repo https://github.com/gagaladie08-pixel/Nova-Rush · [APK 0.2.3](https://github.com/gagaladie08-pixel/Nova-Rush/releases/tag/GagMusic-v0.2.3) · fiches de conception `docs/conception/01` → `21`

## Annexe B — Historique

| Version | Date | Changement |
|---|---|---|
| 0.1 | 27 nov. 2026 | Première version : vision, MVP proposé, 15 thèmes NovaStat, architecture Flutter recommandée, questions ouvertes. |
| 0.2 | 27 nov. 2026 | Navigation réduite à 7 onglets (Accueil, Bibliothèque, Artiste, Album, Playlist, Listening Party, Paramètres proposé) ; spécification détaillée de l'onglet Accueil inspirée de Namida (§5.1). |
| 0.3 | 27 nov. 2026 | **7ᵉ onglet = YouTube** (confirmé) ; les Paramètres passent par l'icône ⚙️ de l'Accueil ; avant-projet de l'onglet YouTube et points CGU à trancher (§5.7). |
| 0.4 | 27 nov. 2026 | Spécification détaillée de l'onglet **Bibliothèque** (§5.2) : en-tête, 10 critères de tri, filtres rapides, recherche, menu d'actions, sélection multiple, états, critères d'acceptation. |
| 0.5 | 27 nov. 2026 | Spécification du **Player & Mini-player** (§5.8) : panneau glissant mini ↔ plein écran, maquettes, gestes, file d'attente, notification, thèmes, réglages, critères d'acceptation. |
| 0.6 | 27 nov. 2026 | **Découverte de GagMusic** dans les branches de `Nova-Rush` : même concept, 7 onglets identiques, 15 thèmes identiques, déjà testé et publié. Ajout du §0 « Décision de continuité » avec 3 options et le blocage de signature APK. |
| 0.11 | 27 nov. 2026 | **§5.3 Artistes : structure Namida uniquement** (sélecteur Artiste/Artiste d'album/Compositeur, grille ronde, bannière + portrait Hero + plage d'années, 4 rubriques repliables, liste intégrée) **+ Top 10 GagMusic inséré** avant les rubriques. 6 décisions (A1→A6) et 15 critères d'acceptation. |
| 0.10 | 27 nov. 2026 | **§5.8.6 File d'attente réécrite d'après Namida uniquement** : en-tête `N/total` + durée restante, 5 utilitaires (recherche, 4 nettoyages, ajout, saut, mélange), titres joués à 30 %, poignée de réordonnancement, retrait avec Annuler, panneau des modes, déplacements en masse optimisés. 6 décisions (F1→F6) et 12 critères d'acceptation. |
| 0.9 | 27 nov. 2026 | **Annexe C — Glossaire « natif »** (plateforme Kotlin vs C/C++/NDK/JNI) ; correction de D2 : l'amplitude ne demande **pas** de C++ en Kotlin/Compose (`MediaExtractor`+`MediaCodec` suffisent). |
| 0.8 | 27 nov. 2026 | **Les 8 questions ouvertes du player sont tranchées** (§5.8.9, D1→D8) : gestes du mini-player, visualisation audio (onde à barres), minuterie sans retour auto, fin de file/répétition, files mixtes et modes, réorganisation vs aléatoire, reprise en pause, habillage du mini-player. Ajout de 9 critères d'acceptation (16→23) et de §5.8.10 (points techniques restants). |
| 0.7 | 27 nov. 2026 | **§5.8 Player réécrit d'après la conception GagMusic validée** : mini-player à 2 boutons, 3 états du player (commandes visibles / immersif 7 s / paroles), tableau des transitions, maintien d'écran allumé, boutons détaillés (en-tête, actions, position, commandes du bas, latéraux), paroles enrichies, file d'attente et 15 critères d'acceptation. Marqueurs ✅ validé / 🔶 proposé / ❓ ouvert. Captures de référence ajoutées dans `docs/references/gagmusic-player/`. |

## Annexe C — Glossaire : « natif » et les mots qui se ressemblent

> Cette annexe existe parce que le mot « natif » est **ambigu** sur Android : il désigne deux choses très différentes. Mieux vaut lever la confusion maintenant que de la retrouver dans le code.

### C.1 « Natif » = la plateforme (Kotlin/Java)

Une **application native Android** est une app écrite **dans le langage de la plateforme**, avec les outils officiels : **Kotlin** (ou Java), **Jetpack Compose** pour l'interface, le **SDK Android** et **Gradle** pour compiler.

- Elle **parle directement à Android**, sans couche intermédiaire.
- Elle démarre plus vite, consomme moins de mémoire, et a **accès immédiat** à toutes les API du système.
- C'est la technologie de **GagMusic** et de **NovaStat**.

Un **plugin/Kotlin** écrit pour Android est dit **natif** par opposition à du code **Dart** (Flutter), qui doit passer par un pont.

### C.2 « Natif » = le processeur (C/C++, machine)

Dans un second sens, le **code natif** désigne du code **compilé en instructions machine** pour le processeur de l'appareil (ARM). C'est le cas du **C/C++** compilé via le **NDK** (*Native Development Kit*).

| Terme | Ce que c'est |
|---|---|
| **NDK** | Le kit Android pour écrire du **C/C++** qui tourne sur le téléphone |
| **JNI** | *Java Native Interface* — le **pont** qui permet à Kotlin d'appeler du code C/C++ |
| **`.so`** | Le fichier compilé produit par du C/C++ (une « bibliothèque native ») |
| **FFmpeg** | Une **grosse bibliothèque C** d'audio/vidéo ; on l'ajoute via NDK + JNI |
| **ABI** | L'architecture du processeur (`arm64-v8a`, `armeabi-v7a`, `x86_64`…) — un `.so` doit être compilé **pour chaque ABI** |

### C.3 Pourquoi la nuance compte pour GagMusic

| Tâche | Besoin réel | Faut-il du C/C++ ? |
|---|---|---|
| Lire et décoder un MP3/FLAC | API Android standard (`MediaExtractor`, `MediaCodec`) | ❌ **Non** — Kotlin suffit |
| Calculer l'amplitude pour la visualisation | Ces mêmes API, boucle de calcul | ❌ **Non** — Kotlin suffit |
| Égaliseur audio | `android.media.audiofx.Equalizer` | ❌ **Non** |
| Lire des formats exotiques (APE, WavPack…) | Souvent FFmpeg | ✅ **Oui** (NDK + JNI) |
| Traitement audio très lourd (DSP temps réel) | Optimisations C/C++ | ⚠️ Souvent, mais pas toujours |
| Interface, navigation, listes, thèmes | Compose | ❌ **Non** |

**Conclusion pour GagMusic :** le projet **n'a besoin d'aucune ligne de C/C++** pour son MVP. La décision de technologie (§7) porte sur **Kotlin/Compose vs Flutter**, pas sur C++ vs Kotlin. Le C++ ne serait envisagé que pour des **formats audio rares**, plus tard, et uniquement si un vrai besoin apparaît.

### C.4 Ce que ça change dans le choix de technologie (§7)

Correction importante par rapport à la version 0.7 du document :

- **GagMusic est en Kotlin/Compose** → quand je disais « il faudrait du code natif pour l'amplitude », c'était **faux** : en Kotlin, on est **déjà** sur la plateforme, tout est accessible directement. C'est un argument **de plus** pour garder Kotlin/Compose.
- **Flutter** aurait besoin d'un **plugin Kotlin** (donc du « natif » au sens C.1) pour lire les fichiers audio et calculer l'amplitude — c'est faisable, mais c'est une **couche de plus** à maintenir.
- Le **C/C++** (sens C.2) n'est nécessaire **ni dans un cas ni dans l'autre** pour le MVP.
