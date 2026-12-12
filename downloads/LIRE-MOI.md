# GagMusic 0.8.14

Le lien direct ne peut pas fonctionner : le dépôt est **privé**, et GitHub répond 404 à
toute URL de fichier brut sans session. Un dépôt privé n'a pas de téléchargement public,
c'est une limite de GitHub, pas un bug de cette version.

Deux façons de récupérer l'APK, toutes deux vérifiables :

1. **Depuis l'espace de travail** : le fichier `downloads/GagMusic-0.8.14.zip` est déjà là,
   il n'y a rien à télécharger.
2. **Depuis GitHub, connecté** : dans l'arborescence du dépôt, ouvrez le dossier
   `downloads/`, cliquez sur `GagMusic-0.8.14.zip`, puis sur le bouton de téléchargement de
   la page (l'icône « Download raw file »). C'est une session GitHub authentifiée qui sert
   le fichier, donc seul votre compte peut le lire.

Ne passez pas par les URL `raw.githubusercontent.com` : elles exigent un jeton et
répondent 404 sans lui, même connecté dans le navigateur.

| Élément | Valeur |
|---|---|
| ZIP | `GagMusic-0.8.14.zip` |
| APK dedans | `GagMusic-0.8.14-debug.apk` |
| Taille du ZIP | 53457883 octets |
| Taille de l'APK | 90 329 557 octets |
| SHA-256 de l'APK | `41c92ffac1c7db7ee1bc4527dca3778ff4196db0fed032df94c0b74abd53b337` |
| versionCode / versionName | 30 / 0.8.14 |
| Signature | clé de test publique `CN=GagMusic Test Key` (empreinte SHA-256 `29:ED:92:05:6F:E6:BB:F5:73:3F:59:D3:74:F0:9F:81:47:29:76:D8:58:25:6B:E6:94:E2:3B:30:9E:CF:D9:D8`) |

SHA-256 du ZIP livré (`downloads/GagMusic-0.8.14.zip`) :
`16d86168136294eff98a6ebf678cb366186bf58d062a89f077618f02f6bf91aa`.

L'empreinte à contrôler est celle de l'**APK** : c'est elle qui identifie le programme
installé.

## Ce qui change

Cette version s'attaque au gel de l'onglet Playlists, revenu malgré le correctif précédent.

- **Plus aucun calcul pendant l'affichage (0.8.14).** La 0.8.13 avait sorti le calcul des
  cartes, mais le premier affichage de l'onglet recalculait encore tout — regroupement des
  albums, onze recettes — sur le fil de l'interface. C'est ce qui refaisait geler l'écran.
  Le ViewModel publie désormais **une seule valeur** : résultats, cartes prêtes et cartes
  grisées ensemble, calculés en arrière-plan. L'écran la lit et la dessine, rien de plus.
- **La grille s'annonce pendant la préparation (0.8.14).** Au tout premier passage, une ligne
  discrète « Préparation de vos playlists intelligentes… » remplace une grille vide.
- **Le calcul attend la bibliothèque (0.8.14).** Rien n'est publié tant que la musique n'est
  pas chargée : le premier résultat affiché est le bon, au lieu d'un passage à vide.
- **Les anciennes listes vides sont reprises (0.8.14).** Une liste laissée par le premier
  parcours sous le nom d'une recette lui revient si elle ne pointe vers aucun fichier encore
  présent — le cas d'une liste qui gardait des références disparues et s'affichait comme une
  playlist classique morte.
- **Les trois recettes redéfinies restent en place (0.8.13).** Rendez-Vous par créneaux de
  6 heures avec un jour sur trois, Coup de Foudre à 10 écoutes dans les 48 h, Diamants Cachés
  chez vos 15 artistes les plus écoutés sur 30 jours.
- **Les cartes grisées restent en place (0.8.13),** en fin d'onglet, avec leur raison chiffrée.

