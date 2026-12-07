# GagMusic 0.6.0

Le lien direct ne peut pas fonctionner : le dépôt est **privé**, et GitHub répond 404 à
toute URL de fichier brut sans session. Un dépôt privé n'a pas de téléchargement public,
c'est une limite de GitHub, pas un bug de cette version.

Deux façons de récupérer l'APK, toutes deux vérifiables :

1. **Depuis l'espace de travail** : le fichier `downloads/GagMusic-0.6.0.zip` est déjà là,
   il n'y a rien à télécharger.
2. **Depuis GitHub, connecté** : dans l'arborescence du dépôt, ouvrez le dossier
   `downloads/`, cliquez sur `GagMusic-0.6.0.zip`, puis sur le bouton de téléchargement de
   la page (l'icône « Download raw file »). C'est une session GitHub authentifiée qui sert
   le fichier, donc seul votre compte peut le lire.

Ne passez pas par les URL `raw.githubusercontent.com` : elles exigent un jeton et
répondent 404 sans lui, même connecté dans le navigateur.

| Élément | Valeur |
|---|---|
| ZIP | `GagMusic-0.6.0.zip` |
| APK dedans | `GagMusic-0.6.0-debug.apk` |
| Taille du ZIP | 53 156 395 octets |
| SHA-256 du ZIP | `ab10ecb1e71f0e780878a0045341e4a3d6ccba81a2dbe9a652d8f4b344d17f51` |
| Taille de l'APK | 90 048 761 octets |
| SHA-256 de l'APK | `453e2820a28a1544e3fdc3e9adf40d2d1842360ca2e57c3812fa100e2876b7a4` |
| versionCode / versionName | 14 / 0.6.0 |
| Signature | clé de test publique `CN=GagMusic Test Key` (empreinte SHA-256 `29:ED:92:05:6F:E6:BB:F5:73:3F:59:D3:74:F0:9F:81:47:29:76:D8:58:25:6B:E6:94:E2:3B:30:9E:CF:D9:D8`) |

## Ce qui change

- **File d'attente** : glisser-déposer par appui long pour réordonner ; glisser à gauche
  pour retirer, à droite pour lire ensuite ; séparateurs « MAINTENANT » et « À suivre » ;
  heure d'arrivée prévue de chaque titre ; recherche dans la file avec le titre en cours
  épinglé ; compteur de répétition visible (« 3/7 ») ; pied de file avec nettoyage des
  doublons ; les boutons haut/bas et la poignée inerte ont disparu.
- **Fiche artiste** : bannière floutée teintée par la pochette, portrait qui chevauche,
  nom et chiffres (« 63 titres · 9 sorties · 2016—2024 »), barre repliée au défilement,
  lecture regroupée en une ligne, blocs Albums / Singles et EP / Participations
  repliables, « Vos écoutes » avec le nombre d'écoutes réel, crédits en puce, note
  personnelle qui ne bloque pas la biographie automatique, actions rares en feuille.
- **Mode démo** dans les réglages : la file fonctionne sans audio, même sans bibliothèque.

Rien de vos fichiers audio n'est modifié : les paroles, pochettes et biographies restent
des données locales à GagMusic.
