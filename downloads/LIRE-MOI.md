# GagMusic 0.5.5

Un seul fichier : `GagMusic-0.5.5.zip`. Ouvrez-le, l'APK est dedans, installez-le
par-dessus la version en place — même clé de signature, aucune désinstallation.

- Téléchargement direct :
  https://github.com/gagaladie08-pixel/GagMusic/raw/arena/e5597935-gagmusic/downloads/GagMusic-0.5.5.zip

## Valeurs

| | |
|---|---|
| ZIP | `GagMusic-0.5.5.zip` |
| APK | 89 950 445 octets · SHA-256 `1bcb0110dcb1e34ac7bb85847e2fa2c8739938edd8b54aa4d1d7869e1ce8dcac` |

## Cette version corrige le gel au démarrage

L'application restait sur « Lecture de votre bibliothèque… » puis Android affichait
« GagMusic ne répond pas ». Ce n'était pas un plantage mais un calcul trop long sur
le fil principal : pour un album de 1500 fichiers, la détection des doublons
comparaît toutes les paires, soit plus d'un million de comparaisons, chacune
relisant les crédits d'artistes des deux fichiers.

Trois changements :

- les doublons d'un album sont cherchés par index (titre + artiste + durée proche)
  au lieu de comparer toutes les paires ;
- la lecture des crédits d'un fichier est mémorisée : elle était recalculée des
  milliers de fois à l'identique ;
- les graphies brutes des noms d'artistes sont indexées une seule fois.

Le résultat affiché est inchangé : mêmes fiches, mêmes albums, mêmes doublons
détectés. Seul le temps de calcul change.

## Si le gel persiste

L'application doit répondre en moins de deux secondes. Si l'écran de lecture dure
encore plusieurs secondes, le ralentissement vient d'ailleurs : envoyer le nombre
de fichiers de la bibliothèque et la durée aproximative du blocage permettra de
cibler la cause au lieu de la deviner.
