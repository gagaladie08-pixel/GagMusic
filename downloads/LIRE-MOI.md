# Télécharger GagMusic 0.5.3

L'APK complet pèse 86 Mo, et le dépôt refuse un fichier de cette taille. Il est donc
découpé en cinq morceaux de 20 Mo, plus un petit script qui les recolle et vérifie le
résultat. Rien à installer pour cela : le script est en Python, déjà présent sur
macOS, Linux et la plupart des distributions.

## Le plus simple : en un clic

1. Ouvrir ce dossier dans le navigateur :
   https://github.com/gagaladie08-pixel/GagMusic/tree/arena/e5597935-gagmusic/downloads
2. Télécharger les **cinq** fichiers `GagMusic-0.5.3-debug.apk.part00N`
   (bouton « Download raw file » sur chacun).
3. Les placer tous les cinq dans le **même dossier**, puis lancer :

   ```
   python3 recolle.py
   ```

Le script recolle les morceaux, vérifie l'empreinte SHA-256 et produit
`GagMusic-0.5.3-debug.apk`. Si un morceau manque ou a été altéré, il le dit
exactement et s'arrête sans produire de fichier douteux.

## Ce que le script doit obtenir

| | |
|---|---|
| Taille | 89 917 686 octets |
| SHA-256 | `80240b00675c8c4623d1c6a037e85e11fcf06ec02b4fd798e58295e44fc9e1b3` |

Ces valeurs viennent du run de CI 47725748250. Si elles correspondent, le fichier est
**exactement** celui qui a été compilé et testé.

## Si vous préférez ne rien exécuter

Travailler avec une session Arena ouverte : l'APK y est déjà prêt à l'emploi sous
`apk/GagMusic-0.5.3-debug.apk`, sans manipulation.

## Rappel sur la signature

Cette version s'installe par-dessus la 0.5.2, sans désinstallation : la clé de
signature est stable depuis la 0.5.2 (empreinte `29:ED:92:05:…`). Seule l'ancienne
0.5.1, signée avec une clé jetable, devait être désinstallée une dernière fois.
