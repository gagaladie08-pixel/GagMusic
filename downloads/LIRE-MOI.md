# GagMusic 0.8.4

Le lien direct ne peut pas fonctionner : le dépôt est **privé**, et GitHub répond 404 à
toute URL de fichier brut sans session. Un dépôt privé n'a pas de téléchargement public,
c'est une limite de GitHub, pas un bug de cette version.

Deux façons de récupérer l'APK, toutes deux vérifiables :

1. **Depuis l'espace de travail** : le fichier `downloads/GagMusic-0.8.4.zip` est déjà là,
   il n'y a rien à télécharger.
2. **Depuis GitHub, connecté** : dans l'arborescence du dépôt, ouvrez le dossier
   `downloads/`, cliquez sur `GagMusic-0.8.4.zip`, puis sur le bouton de téléchargement de
   la page (l'icône « Download raw file »). C'est une session GitHub authentifiée qui sert
   le fichier, donc seul votre compte peut le lire.

Ne passez pas par les URL `raw.githubusercontent.com` : elles exigent un jeton et
répondent 404 sans lui, même connecté dans le navigateur.

| Élément | Valeur |
|---|---|
| ZIP | `GagMusic-0.8.4.zip` |
| APK dedans | `GagMusic-0.8.4-debug.apk` |
| Taille du ZIP | 53 270 248 octets |
| SHA-256 du ZIP | `b2cbdc219a3df7b331cd1f281f3f6ce82327cc7af47ce3cb82aa82d21b204083` |
| Taille de l'APK | 90 147 045 octets |
| SHA-256 de l'APK | `27bdd7e54667b7dabf398bdbcba2646dbf5bb007499ca0dcda7a9f69105f7ad9` |
| versionCode / versionName | 20 / 0.8.4 |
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

- Sources, tests unitaires et lint : verts (CI sur `cdae144`).
- APK compilé, signé avec la clé de test versionnée et publié par la CI (CI sur `cdae144`).
- Tests instrumentés sur émulateur : **non concluants, et ce n'est pas la 0.8.1**. Deux
  exécutions consécutives ont échoué avant toute exécution de test — `Timeout waiting for
  emulator to boot` sur l'une, annulation par une exécution plus récente sur l'autre. Le
  démarrage de l'émulateur en infrastructure est le point de panne : il n'a jamais été
  atteint par cette version. Ce n'est donc pas une preuve de réussite, et je ne la
  présenterai pas comme telle.
