# GagMusic 0.8.5

Le lien direct ne peut pas fonctionner : le dépôt est **privé**, et GitHub répond 404 à
toute URL de fichier brut sans session. Un dépôt privé n'a pas de téléchargement public,
c'est une limite de GitHub, pas un bug de cette version.

Deux façons de récupérer l'APK, toutes deux vérifiables :

1. **Depuis l'espace de travail** : le fichier `downloads/GagMusic-0.8.5.zip` est déjà là,
   il n'y a rien à télécharger.
2. **Depuis GitHub, connecté** : dans l'arborescence du dépôt, ouvrez le dossier
   `downloads/`, cliquez sur `GagMusic-0.8.5.zip`, puis sur le bouton de téléchargement de
   la page (l'icône « Download raw file »). C'est une session GitHub authentifiée qui sert
   le fichier, donc seul votre compte peut le lire.

Ne passez pas par les URL `raw.githubusercontent.com` : elles exigent un jeton et
répondent 404 sans lui, même connecté dans le navigateur.

| Élément | Valeur |
|---|---|
| ZIP | `GagMusic-0.8.5.zip` |
| APK dedans | `GagMusic-0.8.5-debug.apk` |
| Taille du ZIP | 53 286 065 octets |
| SHA-256 du ZIP | `b16ef3ce2d8f5685bbd60ae8af103af06c7d7bd86b7923057f3357396644ccaf` |
| Taille de l'APK | 90 163 452 octets |
| SHA-256 de l'APK | `324daf1459211ec2c35cf6697e897b7db8515d9447cb5e412e84e8fed27b69b9` |
| versionCode / versionName | 21 / 0.8.5 |
| Signature | clé de test publique `CN=GagMusic Test Key` (empreinte SHA-256 `29:ED:92:05:6F:E6:BB:F5:73:3F:59:D3:74:F0:9F:81:47:29:76:D8:58:25:6B:E6:94:E2:3B:30:9E:CF:D9:D8`) |

## Ce qui change

Cette version touche les artistes : l'onglet qui les liste et la fiche qui s'ouvre dessus.

- **L'onglet Artistes est une liste.** Rang, portrait rond, nom, puis sur une deuxième
  ligne « 63 titres · 9 sorties ». Douze noms tiennent à l'écran au lieu de quatre cartes.
  Le triangle lit l'artiste, l'appui long le sélectionne, le chevron ouvre la fiche.
- **Une icône bascule en grille.** Elle montre ce qu'elle va donner : des carrés quand vous
  êtes en liste, des lignes quand vous êtes en grille. Le choix est retenu, même après
  avoir quitté l'application.
- **Tri « Nombre d'écoutes ».** Il range devant les artistes que vous écoutez vraiment,
  puis par nom. Il vient de votre historique local : aucun réseau n'est appelé. Les deux
  tris par nombre de titres restent disponibles, dans les deux onglets.
- **Le bandeau de la fiche ne cache plus l'image.** Il n'y a plus deux dégradés et une
  teinte sur toute la surface : un seul voile qui descend du milieu, donc le haut de la
  photo reste net. Le blanc du nom est lisible là où il est écrit, et nulle part ailleurs.
- **Le bandeau se replie au doigt.** En défilant, l'image s'efface, le portrait passe de
  104 à 36 dp, le nom glisse à côté du portrait et les chiffres viennent dessous. Ce n'est
  pas un remplacement d'un écran par un autre : tout se déplace en continu, sur 212 dp.
- **Les chiffres disent le temps d'écoute total.** La ligne devient
  « 53 titres · 21 sorties · 2 h 29 min » — le temps qu'il faudrait pour tout écouter.
  Le nom et les chiffres sont mesurés puis réduits pour tenir sur une ligne : ils ne sont
  jamais coupés au milieu d'un mot.
- **La fiche est une rangée, pas trois blocs** (0.8.5). Albums, singles et participations
  tiennent dans une seule bande horizontale, la participation marquée sur sa carte. La
  bibliothèque de l'artiste suit, ouverte en permanence, avec les lignes de la bibliothèque.
  Le top 10 passe par un bouton et son propre écran.
- **Participation veut dire « pas l'artiste principal »** (0.8.5). La règle jugeait chaque
  crédit : une seule édition créditée autrement faisait basculer tout l'album. Un album ou un
  single reste dans la fiche quand l'artiste de la page en est l'auteur principal.
- **Même nom et même artiste principal : une seule sortie** (0.8.5). Le suffixe d'édition ne
  compte plus, « X » et « X (Deluxe Edition) » se rejoignent. Un live ou un remix garde son
  titre et sa ligne. « Séparer les éditions » reste au-dessus de la règle et l'annule.
- **Corriger un nom sans chercher page par page** (0.8.5). `TextEncoding.suggestion` propose
  `DestinÉe` là où la réparation structurelle ne voyait rien : `ÃŠ` est une séquence UTF-8
  valide qui vaut `Ê`, pas `É`. La correction survit à un réencodage des fichiers.
- **Un seul titre, aucun type dans les tags : c'est un single** (0.8.5). Le menu garde les
  deux sens, et un fichier étiqueté EP reste un EP.
- **Le bandeau ne se déplie plus au geste** (0.8.4). Tirer vers le bas ne ramène plus le
  portrait au milieu d'une lecture : la page défile, et le bandeau ne se rouvre qu'en arrivant
  au sommet — là où « À propos » attend.
- **Une sortie peut être renommée** (0.8.4). Menu de la rangée → « Corriger le nom de cette
  sortie ». `DestinÃŠe` ne peut pas être réparé automatiquement (la paire `ÃŠ` n'est pas une
  séquence UTF-8 valide), donc la correction est la seule voie. Elle ne change que l'affichage :
  le fichier n'est jamais touché et la sortie garde son identité.
- **Regrouper depuis la fiche** (0.8.4). Appui long sur une rangée, on choisit les autres,
  « Regrouper les éditions » — le même geste que l'onglet Albums.
- **Toute la bibliothèque en photos** (0.8.4). Réglages → « Parcourir les photos de tous les
  artistes ». Traitement du plus grand au plus petit au nombre de titres, uniquement pour les
  artistes auxquels il manque quelque chose, jamais sur un champ verrouillé, arrêté quand
  l'application quitte le premier plan.
- **Le bandeau garde son image et s'épingle** (0.8.3). Le voile ne descend plus à
  74 % que dans le dernier quart ; la photo n'est plus atténuée du tout, et c'est une ombre
  sur le texte — pas un voile sur l'image — qui rend le blanc lisible sur une pochette
  claire. Replié, le bandeau reste collé au bord supérieur : portrait, nom et chiffres ne
  quittent plus l'écran.
- **Les sorties homonymes deviennent lisibles** (0.8.3). Quand plusieurs sorties portent le
  même nom, leur rangée met l'année et le nombre de titres en tête et en pleine intensité :
  cinq « Destinée Supremacy » ne se ressemblent plus.
- **« Mes notes » est retirée** (0.8.3). Le bloc, le bouton et l'entrée du menu ont disparu.
  Une note déjà enregistrée reste dans la base mais n'est plus affichée : elle n'a plus de
  porte d'entrée.
- **Une seule icône fait le tour des vues** (0.8.2). Chaque appui avance d'un cran :
  lignes → 2 colonnes → 3 → 4 → lignes. Le cran est retenu séparément pour chaque onglet,
  et l'icône annonce le suivant. Les albums gagnent au passage la vue en ligne qu'ils
  n'avaient pas.
- **La grille passe à quatre colonnes** (0.8.1). Sur un écran de 360 dp, une case
  fait 71 dp : le cercle reste une cible confortable. La pastille ne rétrécit pas avec le
  cercle — c'est ce qui garde « 82 » lisible — et affiche **le chiffre du tri actif** :
  les titres quand vous triez par titre, les écoutes quand vous triez par écoutes. Le nom
  tient sur une ligne en empruntant la gouttière, et se réduit plutôt que de se couper.
  Sans photo, les initiales restent : une silhouette grise rendrait deux artistes identiques.
- **Les années de carrière passent dans « À propos ».** Avec la durée, la ligne de chiffres
  en portait quatre et n'entrait plus à côté du portrait. L'année est maintenant sous le
  titre « À propos », là où on la cherche.

## Ce qui n'a pas été fait, et pourquoi

- **La fiche n'est pas encore découpée en onglets** (TITRES · ALBUMS · ÉCOUTES · À PROPOS).
  Les quatre onglets tiennent en largeur, mais imposent un nom à 19 dp et déplacent la
  moitié de la page. Le bandeau a été traité d'abord, comme demandé. C'est la prochaine
  étape si vous la voulez.
- **Le temps affiché n'est pas un temps d'écoute.** Votre historique garde la date et
  l'heure de chaque écoute, pas sa durée. Le chiffre affiché est la somme des durées des
  titres de l'artiste, ce qui répond à « combien de temps pour tout écouter ».

Rien de vos fichiers audio n'est modifié : les paroles, pochettes et biographies restent
dans l'application, et aucun fichier n'est renommé ni déplacé.

## Vérifications

- Sources, tests unitaires et lint : verts (CI sur `23f4ecb`).
- APK compilé, signé avec la clé de test versionnée et publié par la CI (CI sur `23f4ecb`).
- Tests instrumentés sur émulateur : **non concluants, et ce n'est pas la 0.8.1**. Deux
  exécutions consécutives ont échoué avant toute exécution de test — `Timeout waiting for
  emulator to boot` sur l'une, annulation par une exécution plus récente sur l'autre. Le
  démarrage de l'émulateur en infrastructure est le point de panne : il n'a jamais été
  atteint par cette version. Ce n'est donc pas une preuve de réussite, et je ne la
  présenterai pas comme telle.
