# File d'attente et page artiste : Namida vs GagMusic

Comparaison établie en lisant le **code source** des deux projets, pas leur documentation.
Namida : dépôt `namidaco/namida`, branche `main`, relevé le 7 décembre 2026 (commit cloné par
`git clone --depth 1`). GagMusic : branche `arena/e5597935-gagmusic`, version 0.5.5 (commit
`c0c4b38`).

Chaque affirmation ci-dessous renvoie à un fichier précis, cité en fin de section, pour que le
lecteur puisse vérifier plutôt que me croire.

---

## 1. File d'attente

### 1.1 Ce que chacun affiche

| Élément de la ligne | Namida | GagMusic |
|---|---|---|
| Pochette | oui, avec **miniature déplaçable** pour réordonner (`draggableThumbnail: true`) | oui, 48 dp, non déplaçable |
| Titre, artiste | oui (`TrackTile`) | oui |
| Durée | oui, colonne de la tuile | oui, texte à droite |
| Numéro de position | oui | oui, sauf pour la piste en cours (icône d'égaliseur) |
| Pistes déjà jouées | **atténuées à 30 %** (`fadeOpacity: isPlayed ? 0.3 : 0.0`) | atténuées à 45 % |
| Piste en cours | surlignée par la tuile | fond teinté + icône |
| Poignée de glissement | à droite, avec le geste de réordonnancement complet | icône décorative, **sans effet** |

Point important : dans GagMusic, la poignée `DragHandle` est dessinée mais **ne réordonne rien**.
Le réordonnancement se fait par les deux petits boutons haut/bas. C'est assumé dans le code
(« a full drag handle needs a reorder state that would fight with the player's own gesture areas »),
mais visuellement, cela ressemble à une fonctionnalité présente qui ne répond pas.

Pire, et c'est vérifié : cette icône porte `contentDescription = "Glisser pour retirer"`, alors
qu'aucun geste ne lui est attaché. Un lecteur d'écran annonce donc une action inexistante, et un
utilisateur qui essaie de faire glisser la poignée comme chez Namida n'obtient rien. C'est le
genre de détail qui donne l'impression que l'application est cassée alors qu'elle fonctionne
autrement.

### 1.2 Gestes et actions

| Action | Namida | GagMusic |
|---|---|---|
| Retirer par glissement | oui, `FadeDismissible` horizontal | oui, glissement horizontal > 96 dp |
| Annuler le retrait | **oui**, `Snackbar` avec bouton, et ferme le snackbar précédent (`_latestSnacky?.close()`) | oui, Snackbar avec « Annuler » qui restaure à l'index d'origine |
| Réordonner par glissement | oui, glissement de la miniature | **non** — boutons haut/bas seulement |
| « Lire ensuite » sur une ligne | oui, via le menu de la tuile | **non** dans la file |
| Recherche dans la file | **oui**, champ dédié avec filtrage et surlignage des résultats | **non** |
| Saut vers le morceau en cours | bouton flottant « Jump », affiché après 1,2 s de défilement | bouton flottant, affiché quand on s'éloigne de plus de 2 lignes |

Le bouton de saut est le seul endroit où les deux se ressemblent vraiment, et GagMusic s'en
inspire explicitement. Sur le reste, Namida est plus riche.

### 1.3 Ce que Namida a et que GagMusic n'a pas du tout

**a) La recherche dans la file.** Namida filtre la file pendant la saisie, garde une carte
« position d'origine → position affichée » pour que les index restent valides, et calcule les
correspondances dans un **isolate** (thread séparé, l. 3 et 173) pour ne pas figer l'interface. Le fichier
`lib/base/queue_search.dart` fait 476 lignes pour cela seul, et importe `dart:isolate` (l. 3) pour calculer hors du fil principal. C'est ce qui manque le plus quand on
a 800 titres en file et qu'on cherche « ce morceau de Rihanna ».

**c) Les files nommées et l'historique des files.** C'est la différence la plus structurante, et
elle n'apparaît pas dans les captures d'écran : Namida conserve **chaque file jouée**, horodatée,
avec sa source (`QueueSource` : playlist, album, artiste, dossier…), son état « favori » et
l'ordre de lecture aléatoire d'origine (`shuffleOrder`). La page `queues_page.dart` les liste, on
peut en restaurer une ancienne, en supprimer, en épingler. GagMusic n'a qu'une seule file vivante,
portée par le lecteur Media3, et **rien n'est conservé** : fermer l'application perd la file.

**d) L'aléatoire réversible.** Namida stocke `shuffleOrder`, donc désactiver l'aléatoire restitue
l'ordre d'origine. GagMusic confie cela à Media3, ce qui fonctionne, mais l'ordre n'est pas
sauvegardé avec la file puisqu'il n'y a pas de file sauvegardée.

### 1.4 Une erreur de conception dans GagMusic, à corriger

Dans GagMusic, l'aléatoire **n'est pas un état indépendant** : c'est une valeur de l'énumération
`RepeatMode`, aux côtés de « répéter la file » et « répéter le titre ». Le bouton de répétition les
fait défiler dans l'ordre `OFF → ALL → SHUFFLE → ONE → TIMES`. Conséquences réelles :

- on ne peut pas être **à la fois** en aléatoire et en répétition de la file, alors que c'est le
  cas d'usage le plus courant d'une soirée musicale ;
- on ne peut pas être en aléatoire et répéter un titre ;
- le libellé « Aléatoire » apparaît dans le menu de répétition, ce qui est contre-intuitif.

Namida sépare correctement les deux : `PlayerRepeatMode` (`none / one / all / allShuffle /
forNtimes`) et un indicateur d'aléatoire distinct, avec `shuffleOrder` pour la réversibilité. La
traduction vers Media3 est triviale (`repeatMode` + `shuffleModeEnabled` sont deux champs
indépendants dans l'API que GagMusic utilise déjà) : c'est un défaut de modélisation, pas une
contrainte technique.

### 1.5 Ce que GagMusic fait mieux, ou aussi bien

- **Le compteur de répétitions libres (2 à 99)** : Namida propose aussi « répéter N fois »
  (`forNtimes`), mais par paliers choisis dans une liste ; GagMusic accepte n'importe quel nombre
  saisi au clavier, et le compte repart à chaque nouveau titre.
- **L'annulation du retrait restaure la position exacte**, ce que le Snackbar de Namida fait aussi
  (`insertInQueue([item], index)`) — égalité.
- **Le libellé du bouton de saut et sa position** sont plus discrets chez GagMusic.

**Sources :** `lib/ui/pages/current_queue_page.dart` (l. 21-533), `lib/controller/player_controller.dart`
(l. 711-860), `lib/controller/queue_controller.dart` (l. 36-190), `lib/class/queue.dart` (l. 1-40),
`lib/base/queue_search.dart` (l. 1-80), `lib/ui/widgets/library/queue_tile.dart` (l. 19-50),
`lib/controller/settings_controller.dart` (l. 180-186).
Côté GagMusic : `ui/screens/QueueSheet.kt`, `MainViewModel.kt` (l. 101-160), `playback/RepeatMode.kt`,
`playback/RepeatCycle.kt`.

---

## 2. Page détail artiste

### 2.1 Structure de la page

| Bloc | Namida | GagMusic |
|---|---|---|
| En-tête | pochette ronde flottante **avec bannière** en fond, dégradé, animation `Hero` | pochette ronde 180 dp, pas de bannière |
| Titre | oui, avec le nombre de titres **et la plage d'années** (`_yearsRangeFormatted`) | oui, sans plage d'années |
| Biographie | non intégrée à la page (renvoie vers la source d'image / le menu) | **oui** : texte local éditable, source conservée, recherche en ligne à la demande, champs verrouillables |
| Albums | section « Albums », **repliable**, tri global respecté, repli par défaut mémorisé | une **rangée horizontale** par catégorie (`Album`, puis « Participations ») |
| Singles et EP | **section distincte**, repliable elle aussi, avec son propre état | mélangés aux albums, filtrés par type |
| Compilations / extraits | **section « Extras »** séparée | non distinguée |
| Titres | liste complète sous les albums | « Top 10 personnel » (calculé sur les écoutes réelles), puis un bouton vers la bibliothèque de l'artiste |
| Recherche | oui, dans la page | non |
| Menu | long appui : lecture, insertion, playlist, image, etc. | menu « trois points » explicite, plus lisible |
| Pochette | choisie automatiquement (Last.fm, dossier, fichier local), navigable en plein écran, sauvegardable | choisie à la main ou cherchée en ligne, source créditée |

### 2.2 Le découpage des noms : Namida est configurable, GagMusic a des règles figées

C'est le point le plus instructif, et il concerne directement les doublons que vous avez signalés.

Namida n'a **pas** d'algorithme intelligent. Il a une **liste de séparateurs modifiable** :

```dart
trackArtistsSeparators = ['&', ',', ';', '//', ' ft. ', ' x ']  // défaut
trackArtistsSeparatorsBlacklist = const []                        // vide par défaut
// sur la build « Kuru » uniquement (IS_KURU_BUILD) :
//   ['T & Sugah', 'Miles & Miles']
```

L'utilisateur peut modifier ces deux listes dans les réglages. La liste noire est **vide par
défaut** dans Namida standard : c'est un emplacement prévu, que l'utilisateur remplit lui-même. Si « Earth, Wind & Fire » est coupé
à tort, il ajoute le nom à la liste noire, et c'est réglé — sans attendre une mise à jour de
l'application.

GagMusic a repris exactement ces séparateurs par défaut, puis a ajouté des heuristiques
(protection d'une liste interne de noms, refus de couper sur une initiale seule, choix de la
lecture qui explique le plus de personnes, plafond à 16). C'est plus intelligent, mais **figé** :
la liste des noms protégés est dans le code (`ArtistCredits.protected`, 19 noms), et l'utilisateur
ne peut rien y ajouter. Le réglage « Crédits d'artistes » n'offre que deux valeurs globales :
« Découper les crédits » ou « Garder le tag tel quel ».

La conséquence pratique est mesurable : un nom absent de ces 19 entrées, et contenant une virgule
ou une esperluette, sera coupé à tort sans aucun recours — sauf à mettre toute la bibliothèque en
mode « garder le tag tel quel », ce qui réintroduit les fiches agrégées.

C'est un manque réel : la liste noire modifiable est une fonctionnalité simple, et c'est elle qui
règle les cas résiduels sans nouvelle version. Elle existe chez Namida depuis longtemps.

### 2.3 Identité de l'artiste

| | Namida | GagMusic |
|---|---|---|
| Clé d'identité | le **nom** (chaîne), avec découpage configurable | le **nom normalisé** (accents retirés, casse ignorée, caractères invisibles supprimés) depuis la 0.5.5 |
| Identifiants externes | MusicBrainz utilisé pour la pochette/biographie, jamais pour regrouper | idem depuis la 0.5.4 : identifiant majoritaire conservé pour la biographie et le portrait, mais le nom reste la clé |
| Fusion manuelle de deux fiches | **non** dans le code lu | **non** |

Ni l'un ni l'autre ne permet de fusionner deux graphies réellement différentes (« Aya Nakamoura »).
Namida évite le problème autrement : comme il ne tente pas de deviner, il ne crée pas de doublons
par erreur d'identifiant. GagMusic a dû corriger ce défaut en 0.5.4-0.5.5, ce qui explique les
allers-retours que vous avez subis.

### 2.4 Ce que GagMusic fait mieux

- **La biographie est une donnée locale de première classe** : texte éditable, source conservée,
  verrouillage des champs, recherche en ligne à la demande et jamais automatique par défaut.
  Namida n'a rien d'équivalent dans la page artiste.
- **Le « Top 10 personnel »** calculé sur les écoutes réellement validées (une minute jouée), avec
  la mention explicite qu'aucun classement mondial n'est utilisé. Namida n'a pas cette vue.
- **Les crédits affichés** : chaque photo et chaque biographie porte sa source et ses crédits,
  visibles en clair. C'est une exigence de licence que Namida ne met pas en avant.
- **La fiche signale l'ambiguïté d'identité** depuis la 0.5.5 (« plusieurs identifiants
  MusicBrainz trouvés ») au lieu de faire un choix silencieux.

### 2.5 Ce que Namida fait mieux

- **La séparation Albums / Singles & EP / Extras** en trois sections repliables, avec l'état de
  repli mémorisé d'une session à l'autre. Chez GagMusic, tout est mélangé dans des rangées
  horizontales sans distinction claire.
- **La bannière et la pochette automatique** : Namida cherche une image par artiste (Last.fm,
  dossier de l'artiste, fichier audio), la met en cache, permet de la remplacer, et affiche une
  bannière grand format. GagMusic affiche un cercle avec les initiales quand aucune image n'a été
  choisie.
- **La plage d'années** dans le sous-titre et **le nombre de titres** : information immédiate sur
  l'ampleur de la discographie présente.
- **La recherche dans la page** de l'artiste.
- **La liste complète des titres** sous les albums, alors que GagMusic n'en montre que dix suivis
  d'un bouton.

**Sources :** `lib/ui/pages/subpages/artist_tracks_subpage.dart` (l. 30-300),
`lib/ui/dialogs/common_dialogs.dart` (l. 79-106), `lib/ui/widgets/network_artwork.dart` (l. 485-525,
528-568), `lib/core/extensions.dart` (l. 200-235), `lib/class/split_config.dart` (l. 30-56),
`lib/controller/settings_controller.dart` (l. 180-186), `lib/ui/pages/artists_map_page.dart`,
`lib/ui/pages/artists_page.dart`.
Côté GagMusic : `ui/screens/CatalogScreens.kt` (l. 110-205), `data/Catalog.kt` (l. 12-120 et 186-280),
`data/Models.kt`, `data/InvisibleText.kt`.

---

## 3. Verdict, sans complaisance

**File d'attente : Namida gagne nettement.** Recherche dans la file, réordonnancement par
glissement, files sauvegardées avec leur historique, et surtout une séparation correcte entre
aléatoire et répétition — GagMusic n'a aucun de ces quatre points. Son seul avantage réel est le
compteur de répétitions libre, et l'annulation au bon index.

**Page artiste : match nul, avec des forces opposées.** Namida a une page mieux structurée et plus
informatique (bannière, trois sections d'albums, plage d'années, recherche, liste complète).
GagMusic a une fiche plus riche humainement (biographie éditable sourcée, Top 10 personnel, crédits
des images, alerte d'identité ambiguë). Aucune des deux n'est une version dégradée de l'autre.

**Le manque le plus coûteux côté GagMusic** n'est pas visuel : c'est la **liste noire de séparateurs
modifiable**. C'est elle qui aurait évité les trois versions successives consacrées aux doublons,
parce qu'elle déplace la décision vers vous au lieu de la coder en dur.

**Le défaut le plus grave à corriger** est la fusion entre aléatoire et mode de répétition. Ce n'est
pas une question de goût : c'est une modélisation fausse que l'API Media3 permet de corriger en
quelques lignes, et elle vous prive aujourd'hui d'une combinaison de lecture élémentaire.
