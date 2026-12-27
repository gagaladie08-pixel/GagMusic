# Égaliseur et effets sonores (écran codé le 27/12/2026 ; effets, « Sec » et « Largeur » à développer)

Demande du propriétaire : l'écran « Égaliseur » a deux sections, au style premium GagMusic
(fond sombre, couleur d'accent du thème, coins coupés, titres en police du thème).

## Section « Égaliseur » (tout garder)
- Interrupteur « Appliquer les paramètres ».
- Préréglages, tous visibles sur quatre colonnes : Personnalisé, Normal, Plat, Basse, Aigus, Pop, Rock, Jazz,
  Blues, Classique, Dance, Hip-hop, Folk, Campagne, Heavy metal, Doux.
- Curseurs par fréquence : 31, 63, 125, 250, 500 Hz, 1, 2, 4, 8, 16 kHz.
- « Améliorer » : accentuation des basses et des aigus, avec remise à zéro.
- « Réverbération » : Délai initial, Taille de la salle, Mouillé, Amortissement
  (« Humide » dans le modèle : doublon de « Mouillé », renommage proposé, à confirmer), Sec, Largeur.

## Section « Effets sonores » : grille de TROIS colonnes, une illustration par effet, tous GRISÉS (« Bientôt »)
Effet Spatial, HIFI, Studio d'enregistrement, Concert en direct, Voix HD, Rock électronique,
Caisson de basse, Basse, Pop, Rock, Jazz, Aigus, Campagne, Doux, Blues, Danse.
La liste vient de captures d'une autre appli : demander s'il en manque (entre Basse et Pop, ou après Danse).

## Pour le développeur (à vérifier sur le téléphone)
- `android.media.audiofx.Equalizer` : nombre de bandes imposé par l'appareil (souvent 5).
  Pour 10 bandes, étudier `DynamicsProcessing` (Android 9+) ou un traitement audio Media3.
- Réverbération : `EnvironmentalReverb` / `PresetReverb` ne couvrent pas tous les réglages
  (« Largeur », « Sec ») : ne pas afficher un réglage sans effet réel.
- L'égaliseur actuel (préréglages) est mémorisé dans `PlayerPrefs`.
- Quand on développe un effet : le dégriser seulement une fois qu'il agit vraiment sur le son.
