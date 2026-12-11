# GagMusic 0.8.11

Le lien direct ne peut pas fonctionner : le dépôt est **privé**, et GitHub répond 404 à
toute URL de fichier brut sans session. Un dépôt privé n'a pas de téléchargement public,
c'est une limite de GitHub, pas un bug de cette version.

Deux façons de récupérer l'APK, toutes deux vérifiables :

1. **Depuis l'espace de travail** : le fichier `downloads/GagMusic-0.8.11.zip` est déjà là,
   il n'y a rien à télécharger.
2. **Depuis GitHub, connecté** : dans l'arborescence du dépôt, ouvrez le dossier
   `downloads/`, cliquez sur `GagMusic-0.8.11.zip`, puis sur le bouton de téléchargement de
   la page (l'icône « Download raw file »). C'est une session GitHub authentifiée qui sert
   le fichier, donc seul votre compte peut le lire.

Ne passez pas par les URL `raw.githubusercontent.com` : elles exigent un jeton et
répondent 404 sans lui, même connecté dans le navigateur.

| Élément | Valeur |
|---|---|
| ZIP | `GagMusic-0.8.11.zip` |
| APK dedans | `GagMusic-0.8.11-debug.apk` |
| Taille du ZIP | 53 431 212 octets |
| Taille de l'APK | 90 313 172 octets |
| SHA-256 de l'APK | `e7ed342f55b34392fe1f8ef25ef1fe68464f0958377d132fe2b781203d8a8070` |
| versionCode / versionName | 27 / 0.8.11 |
| Signature | clé de test publique `CN=GagMusic Test Key` (empreinte SHA-256 `29:ED:92:05:6F:E6:BB:F5:73:3F:59:D3:74:F0:9F:81:47:29:76:D8:58:25:6B:E6:94:E2:3B:30:9E:CF:D9:D8`) |

SHA-256 du ZIP livré (`downloads/GagMusic-0.8.11.zip`) :
`2a79e22611fe5e227de3a3364c3c40b6882be9021107cf4b045dc7bb36ad7978`.

L'empreinte à contrôler est celle de l'**APK** : c'est elle qui identifie le programme
installé. Celle du ZIP dépend de l'emballage : le ZIP contient ce fichier, donc son empreinte
ne peut pas figurer dedans — elle est publiée ici, à côté du fichier.

## Ce qui change

Cette version touche les playlists intelligentes : elles ne se nomment plus et ne se créent
plus, elles apparaissent quand votre bibliothèque a de quoi les remplir.

- **Pas de nom à choisir, pas de bouton à chercher (0.8.11).** Une playlist intelligente
  porte le nom de sa recette — Signature Nova, Diamants Cachés, Retour de Flamme, Panorama,
  Constellation, Backstage Pass, Triptyque, Coup de Foudre, Rendez-Vous, Hors des Radars.
  Elle apparaît d'elle-même dans l'onglet Playlists dès que ses conditions sont réunies :
  des cœurs et des écoutes pour la première, des sorties regroupées pour Panorama, plus de
  deux artistes pour Constellation, une bibliothèque lisible pour Backstage Pass.
- **Elle disparaît d'elle-même (0.8.11).** Plus de cœurs ni d'écoutes : la carte s'en va.
  Rien n'est supprimé de votre bibliothèque, aucune piste n'est copiée : le calcul est refait
  à chaque ouverture à partir du cœur, de l'historique et des sorties regroupées.
- **Ce qui n'apparaît jamais (0.8.11).** Six recettes sans méthode de calcul validée
  (Passerelle, Odyssée Nova, Caméléon, Atlas Nova, Résonance, Fil Rouge) ne s'affichent pas,
  même vides, et Terrain d'Entente attend que vous choisissiez deux références : jamais de
  carte qui ouvre sur une liste vide.
- **Une intelligente ne se modifie pas (0.8.11).** Sur son écran, pas de renommage, pas de
  duplication, pas de suppression : son nom est celui de la recette, et sa durée de vie est
  celle de ses conditions. Les playlists classiques gardent tout cela.
- **L'Accueil suit (0.8.11).** Une recette épinglée s'y retrouve avec son vrai nombre de
  titres, calculé comme sur son écran ; l'ancien compteur lisait la liste stockée, vide par
  construction, et affichait « 0 morceau ».
- **La bonne fenêtre s'ouvre (0.8.10).** Le bouton « Intelligente » menait à un écran mort
  qui annonçait « 17 concepts, pas encore générés » avec d'anciens noms. Il mène maintenant au
  parcours réel, et cet écran n'existe plus.
- **L'écran s'ouvre tout seul quand il s'éteint (0.8.9).** Pendant la lecture, si le morceau a
  des paroles synchronisées, l'écran de veille se pose sur le verrouillage dès que la dalle
  s'éteint. Réglages → Paroles en veille → « Dès que l'écran s'éteint pendant la lecture ».
- **Une autorisation à donner une fois (0.8.9).** Depuis Android 14, seul le propriétaire du
  téléphone peut accorder ce droit (Réglages → Accès spéciaux → Plein écran). L'écran de veille
  affiche un bouton qui ouvre exactement cette page, et un message clair si elle est refusée —
  au lieu de ne rien faire et de laisser croire à une panne.
- **Ce qui n'allume jamais l'écran (0.8.9).** Pas de musique, morceau en pause, paroles sans
  horodatage, écran déjà ouvert, autorisation refusée : l'écran reste noir et rien ne se passe.
- **Les paroles sur l'écran de veille (0.8.8).** Un écran noir, la phrase chantée au
  centre, la suivante en dessous ; ou tous les vers qui montent lentement. Les deux rendus
  existent, le choix est dans Réglages → Paroles en veille. L'écran se pose par-dessus le
  verrouillage, reste allumé, et ne s'arrête que sur votre geste.
- **La synchronisation vient du lecteur, pas d'une copie (0.8.8).** Le service publie la
  position réelle du morceau ; l'écran la lit. Aucune dérive au bout de vingt minutes.
  Quand les paroles portent des temps par mot, la barre avance au mot ; sinon au vers.
- **Deux portes d'entrée (0.8.8).** La tuile « Paroles en veille » du volet rapide, et un
  bouton dans la notification de lecture. La tuile n'est active que si un morceau joue avec
  des paroles connues.
- **Ce que l'écran refuse d'afficher (0.8.8).** Une traduction dont le nombre de vers ne
  correspond pas est écartée plutôt que décalée. Un texte sans horodatage défile au rythme
  de la piste et le dit. Sans paroles, l'écran montre le morceau, pas un rectangle vide. Un
  fichier masqué ne ressurgit jamais.
- **Les limites, dites franchement (0.8.8).** Android n'autorise aucune application à
  rallumer l'écran d'elle-même quand il s'éteint : la veille s'ouvre donc sur un geste, puis
  reste en place. L'empreinte sous l'écran peut ne pas répondre sur cette surface — un appui
  long n'importe où la quitte toujours. Le texte est gris plutôt que blanc et dérive
  lentement, pour ne pas marquer la dalle.
- **Les playlists intelligentes arrivent** (0.8.7). L'onglet Playlists range les deux
  types dans la même grille et ajoute un filtre « Toutes / Classiques / Intelligentes »,
  présent seulement quand les deux existent. Une carte porte le badge « Intelligente ».
- **Onze recettes calculent vraiment** (0.8.7) : Signature Nova, Diamants Cachés, Coup de
  Foudre, Retour de Flamme, Rendez-Vous, Hors des Radars, Panorama, Constellation, Backstage
  Pass, Terrain d'Entente, Triptyque. Elles ne copient aucun fichier : chaque ouverture
  recalcule les titres à partir de vos règles, du cœur, de l'historique et de la bibliothèque.
- **Six recettes restent au concept** (0.8.7) : Passerelle, Odyssée Nova, Caméléon, Atlas
  Nova, Résonance, Fil Rouge. Elles sont proposées avec leur explication, ne peuvent pas
  être choisies et ne rendent **aucun résultat inventé**.
- **Aucun Aléatoire sur une intelligente** (0.8.7). La file construite depuis une recette
  garde l'ordre de la recette : le cycle des modes saute l'état Aléatoire, et un tirage
  aléatoire demandé sur cette file est refusé.
- **Créer une intelligente suit un parcours** (0.8.7) : nom, recette, réglages (nombre
  maximal, artiste de départ, second univers quand la recette en a besoin), aperçu du
  nombre de titres et de la durée, puis enregistrement. Rien n'est créé avant la fin.
- **Le détail d'une intelligente dit ce qu'elle fait** (0.8.7) : nombre de titres, durée,
  note de calcul, « Recalculer maintenant », duplication qui conserve la recette et les
  réglages, épinglage. Ni réorganisation ni retrait à la main : la liste ne possède rien.
- **Le masquage vaut aussi dans les recettes** (0.8.7). Un titre masqué ne ressort jamais,
  y compris quand il est le plus écouté de son artiste.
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
- **Le mini player prend la pochette pour surface** (0.8.6). La même image, agrandie, floutée et
  voilée, avec la vignette nette à gauche. Aucune requête en plus : c'est l'image déjà chargée
  dessinée deux fois. Le bandeau garde 88 dp, animés — un saut d'un cadre faisait danser la liste.
- **Ce qui manquait au geste du mini player** (0.8.6). Bouton précédent ; tirer vers le bas range
  le bandeau, il revient au morceau suivant ; appui long sur la pochette pour la file d'attente ;
  et la barre de progression se glisse ou se tape directement. Le temps restant et la place dans
  la file s'affichent à droite. La pochette tourne doucement pendant la lecture.
- **Le casque trouve de la musique** (0.8.6). La session média rend sa file au système quand il la
  demande, au lieu d'un lecteur vide.
- **L'encart de l'onglet Albums est supprimé** (0.8.6). Il était devenu faux : il affirmait qu'un
  album d'un seul fichier ne devient pas un single, ce qui n'est plus la règle depuis 0.8.5.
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

- Sources, tests unitaires et lint : verts (CI sur `0c3b6b7` puis `2a0a6cb`).
- APK compilé, signé avec la clé de test versionnée et publié par la CI (CI sur le commit de cette version).
- Tests instrumentés sur émulateur : **non concluants, et ce n'est pas la 0.8.1**. Deux
  exécutions consécutives ont échoué avant toute exécution de test — `Timeout waiting for
  emulator to boot` sur l'une, annulation par une exécution plus récente sur l'autre. Le
  démarrage de l'émulateur en infrastructure est le point de panne : il n'a jamais été
  atteint par cette version. Ce n'est donc pas une preuve de réussite, et je ne la
  présenterai pas comme telle.
