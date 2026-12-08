# GagMusic 0.7.0

Le lien direct ne peut pas fonctionner : le dépôt est **privé**, et GitHub répond 404 à
toute URL de fichier brut sans session. Un dépôt privé n'a pas de téléchargement public,
c'est une limite de GitHub, pas un bug de cette version.

Deux façons de récupérer l'APK, toutes deux vérifiables :

1. **Depuis l'espace de travail** : le fichier `downloads/GagMusic-0.7.0.zip` est déjà là,
   il n'y a rien à télécharger.
2. **Depuis GitHub, connecté** : dans l'arborescence du dépôt, ouvrez le dossier
   `downloads/`, cliquez sur `GagMusic-0.7.0.zip`, puis sur le bouton de téléchargement de
   la page (l'icône « Download raw file »). C'est une session GitHub authentifiée qui sert
   le fichier, donc seul votre compte peut le lire.

Ne passez pas par les URL `raw.githubusercontent.com` : elles exigent un jeton et
répondent 404 sans lui, même connecté dans le navigateur.

| Élément | Valeur |
|---|---|
| ZIP | `GagMusic-0.7.0.zip` |
| APK dedans | `GagMusic-0.7.0-debug.apk` |
| Taille du ZIP | 53 278 295 octets |
| SHA-256 du ZIP | `40c55e84db5fc65e59c94357ecc52b649575aef56407a007505b663ce9e4d40e` |
| Taille de l'APK | 90 081 518 octets |
| SHA-256 de l'APK | `1a530dfa9aa81461b3d3349cd75ae7c366a9954f78749f24ae32a5216379214e` |
| versionCode / versionName | 15 / 0.7.0 |
| Signature | clé de test publique `CN=GagMusic Test Key` (empreinte SHA-256 `29:ED:92:05:6F:E6:BB:F5:73:3F:59:D3:74:F0:9F:81:47:29:76:D8:58:25:6B:E6:94:E2:3B:30:9E:CF:D9:D8`) |

## Ce qui change

Cette version ne touche qu'à la bibliothèque, l'écran que vous ouvrez le plus.

- **En-tête compact** : le titre, le nombre de morceaux et la durée tenaient 300 dp à eux
  seuls et repoussaient le premier titre sous l'écran. Tout tient désormais sur une ligne :
  titre et sous-titre à gauche, lecture, aléatoire, recherche et tri à droite. Environ
  96 dp au lieu de 300, soit trois morceaux de plus visibles dès l'ouverture. La fiche
  artiste reçoit le même traitement pour que les deux écrans parlent la même langue.
- **Saut alphabétique** : une barre de lettres sur le bord droit ; appuyez ou glissez pour
  atteindre une lettre. Seules les lettres qui existent apparaissent, les titres qui
  commencent par un chiffre, un guillemet ou un emoji sont réunis sous « # », les accents
  sont repliés (É sous E). Une bulle affiche la lettre choisie, le téléphone vibre à chaque
  changement, et la barre s'efface pendant une recherche puisqu'elle ne décrirait plus les
  résultats affichés.
- **Tri par nombre d'écoutes** : un nouveau critère dans le menu de tri. Les morceaux jamais
  écoutés passent en fin de liste, jamais au milieu ; à égalité, l'ordre alphabétique
  tranche. Le mode croissant met les plus écoutés en dernier.
- **Sélection** : la barre annonce « 12 titres · 41 min · 380 Mo », permet de tout
  sélectionner ou d'inverser, et range « Cacher » avant l'effacement. La confirmation
  d'effacement donne la taille réelle détruite et dit clairement qu'aucune annulation
  n'existe : les fichiers sont supprimés de l'appareil, pas seulement de l'application. Si
  vous voulez juste les retirer de l'application, « Cacher » fait cela sans rien détruire.
- **Lecteur immersif** : quand les commandes s'effacent, le titre et l'artiste restent
  affichés sous la pochette. Ils n'existaient que dans l'en-tête, qui disparaît justement
  à ce moment-là : l'écran devenait une pochette sans nom.
- **Position de défilement** : chaque écran garde la sienne. Ouvrir un artiste puis revenir
  ne vous renvoie plus en haut de la bibliothèque, et l'onglet Favoris ne partage plus sa
  position avec l'onglet Bibliothèque.

Rien de vos fichiers audio n'est modifié : les paroles, pochettes et biographies restent
des données locales à GagMusic. La base de données n'a pas changé de version : vous pouvez
installer par-dessus la 0.6.0 sans perdre vos écoutes ni vos réglages.
