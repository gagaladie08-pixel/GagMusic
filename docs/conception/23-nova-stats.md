# Nova, onglet Stats de GagMusic

## Principe

Nova (NovaStats) calcule les statistiques : classements, Billboard, certifications, Panthéon, Hall of Fame,
Nova Awards. Elle vit dans GagMusic comme **huitième onglet, « Stats »**. Une seule application, un seul
paquet (`com.gagmusic.app`).

GagMusic est la **source des écoutes**. Elle connaît exactement ce qu'elle joue et valide déjà chaque
écoute. Nova n'a donc plus à deviner ce que joue le téléphone en lisant les notifications, ce qui était
fragile et ne fonctionnait plus.

## Comment ça marche

1. Le lecteur de GagMusic enregistre une écoute dans son journal (`ListenEvent`) quand elle est validée.
2. `GagApplication` surveille ce journal et la liste des morceaux. `StatsBridge` décrit chaque écoute avec son
   morceau (titre, artiste, album, durée) et la remet au module Stats.
3. `GagListenStatsImporter` la copie dans la base de Nova. Chaque écoute porte un **numéro stable** : la même
   écoute n'est jamais comptée deux fois, même si l'import se répète à chaque lancement.
4. Quand de nouvelles écoutes arrivent, Nova recalcule ses classements, certifications et statuts.

Une écoute dont le morceau a quitté la bibliothèque ne peut plus être décrite : elle est ignorée lors des
imports suivants (elle a été transmise le jour où elle a eu lieu).

## Organisation du code

| Élément | Rôle |
|---|---|
| `stats/` | Module Gradle de bibliothèque, code de NovaStats 0.22.83 repris sans changement de logique. Namespace `com.novastats.app`. |
| `GagApplication` | Hérite de `NovaStatsApp` : la base, les workers et les canaux de notification de Nova vivent dans le même processus. |
| `data/StatsBridge.kt` | Transforme le journal d'écoutes de GagMusic en écoutes pour Nova (testé dans `StatsBridgeTest`). |
| `ui/GagApp.kt` | Onglet « Stats » (dernier), qui suit le thème choisi dans GagMusic ; ouverture depuis une notification de Nova. |
| `MainActivity` | Transmet les ouvertures depuis les notifications de Nova et lance sa vérification de santé au retour dans l'app. |

## Limites connues

- **Seules les écoutes faites dans GagMusic sont comptées.** Spotify, YouTube Music et les autres lecteurs ne
  sont plus suivis.
- **L'ancien historique n'est pas repris tout seul** : il faut importer une sauvegarde de Nova (réglages de
  l'onglet Stats). La sauvegarde du dépôt COMPREHENSION-NOVA s'arrête au 7 juillet 2026.
- **Aucune clé de service en ligne n'est fournie** (Last.fm, Spotify, Fanart, Google…) : elles avaient été
  publiées par erreur et doivent être renouvelées. Les builds les lisent dans les variables d'environnement
  du même nom ou dans `local.properties` ; sans elles, l'enrichissement en ligne de Nova est limité.
- Le module Stats déclare encore l'ancien service d'écoute des notifications. Il n'est plus nécessaire et
  l'accès aux notifications n'a pas à être accordé.
- Non éprouvé sur téléphone : l'import réel, l'onglet et les notifications de Nova.
- L'APK est plus lourd (environ 90 Mo) et la compilation plus longue (environ 12 minutes) ; Gradle dispose de
  4 Go de mémoire pour l'empaqueter.

## Un seul thème pour toute l'appli

GagMusic et Nova avaient chacun leurs quinze thèmes, avec les mêmes couleurs principales mais des identifiants
différents (`cyber` / `cyber_nova`, `queen` / `slay_queen`, etc.). `ThemeLink` (dans `ui/theme/`) les associe un
à un. `GagApplication.linkThemes()` s'en sert :

- au démarrage, le thème choisi dans GagMusic est recopié dans les réglages de Nova ;
- si l'utilisateur change de thème dans GagMusic, l'onglet Stats suit ;
- si l'utilisateur change de thème dans les réglages de l'onglet Stats, GagMusic suit ;
- un thème personnalisé n'a pas de jumeau dans la liste de Nova : l'onglet Stats utilise alors celui de GagMusic (voir l'étape 2).

Chaque recopie est ignorée quand les deux côtés sont déjà d'accord, ce qui évite qu'ils se renvoient la balle.
Les moteurs de rendu restent séparés pour l'instant : les écrans de GagMusic utilisent encore `GagTheme`.

### Étape 2 : GagMusic décrit son thème comme Nova

Les quinze thèmes sont identiques des deux côtés (couleurs, polices, coins, durées) ; seuls les noms de styles
d'icônes diffèrent. `ThemeLink.novaTheme(spec)` donne le `NovaTheme` complet d'un thème de GagMusic (jumeau exact
pour un préréglage, thème Nova construit pour un thème personnalisé). `GagTheme` le publie dans `LocalNovaTheme`
et `LocalNovaFonts`, avec les polices locales de GagMusic : n'importe quel écran peut donc utiliser les effets,
formes et graphiques de Nova sans changer de moteur. L'onglet Stats prend le thème personnalisé de GagMusic quand
il est choisi. Un test garde les deux catalogues identiques.

### Étape 3 : les effets de Nova dans GagMusic (début)

`ThemeFxHost` (Nova) entoure maintenant le contenu des pages et des onglets de GagMusic. Il apporte les effets
signature de chaque thème : glitch et scanlines (Cyber Nova), rideau (Velvet Stage), flash noir et blanc au toucher
(Pink Venom), bulles (Pink Y2K), paillettes (Rainbow Pop), confettis (Survivor), etc. Ils se déclenchent à chaque
changement d'onglet (`ThemeEvents.tabChanged()`).

- Le voile d'ambiance animé de Nova couvre tous les écrans ; `UniverseBackdrop` ne garde alors que la couleur de fond.
  Le thème personnalisé (sans ambiance chez Nova) et le mode sans effets gardent le dessin de GagMusic.
- L'accueil de GagMusic affiche la carte « Artiste de la semaine » de Nova (`ArtistOfTheWeekCard`), avec la pochette
  d'un titre local de cet artiste quand Nova n'a pas de portrait ; « Voir les charts » ouvre l'onglet Stats.
- Un hôte placé dans un autre hôte ne fait rien : l'onglet Stats (qui a déjà le sien) n'a pas d'effets doublés.
- Le réglage « effets » de l'apparence coupe tout (`active = false`), sans changer la structure de l'écran.
- Le lecteur plein écran a son propre hôte : l'ambiance y est dessinée et l'effet se joue à son ouverture.
- La barre du bas utilise `ThemedTabIcon` de Nova (icônes habillées et animées selon le thème ; glyphes dessinés pour
  Accueil et Stats) et surligne l'onglet choisi avec la forme du thème. Effets désactivés : anciennes icônes.

## Stats intégré : sans détection, avec l'apparence de Nova partout (0.8.24)

- `NovaHost.embedded` retire la détection : bandeaux, pages de réglages, services et récepteurs. Les écoutes viennent
  seulement de GagMusic, et « En cours de lecture » montre ce que montre le mini-player.
- Sur l'onglet Stats, l'en-tête GagStats est le seul ; ailleurs GagMusic porte le même en-tête (`BrandBar`).
- `GagTheme` appelle `novaColorScheme`, `novaTypography` et `novaShapes` : mêmes couleurs, mêmes textes et mêmes
  formes que Stats. Cartes, titres, icônes et barre d'onglets suivent le même style.

## Ce que GagMusic lit dans Stats (0.8.25)

Lecture seule, par `HostStats` : les écoutes confirmées et les photos d'artistes.

- photos d'artistes : uniquement celles de Stats, sinon les initiales ;
- tri des artistes et Top 10 : Semaine, Mois, Année, Tout (défaut), coupés comme dans Stats ;
- playlists intelligentes : même historique, règles inchangées ;
- pochettes et titres : chaque côté garde les siens.

Une écoute retrouve son morceau par les textes transmis par GagMusic, sinon par titre et artiste.

## Temps d'écoute et seuil (remplace « Comment ça marche » pour les nouvelles écoutes)

- Un seul seuil pour GagMusic et Stats : 15, 30 (défaut), 60 ou 90 s. Un titre plus court compte s'il est écouté jusqu'au bout.
- Stats enregistre lui-même les écoutes depuis le service de lecture (`HostRecorder`), avec le temps réellement écouté.
- Seules les écoutes du journal de GagMusic antérieures à cette mise à jour sont encore copiées. Leur temps est estimé
  avec la durée du morceau.
- Limite : un historique GagMusic restauré qui contient des écoutes postérieures à la mise à jour ne les ajoute pas à Stats.
