# GagMusic 0.8.15

## Récupérer l’APK

Le dépôt GitHub est privé : le lien brut ne fonctionne qu’avec une session autorisée. Dans l’espace de travail, ouvrez `downloads/GagMusic-0.8.15.zip` et téléchargez-le depuis le visualiseur. Le ZIP contient l’APK et ce guide.

Le fichier APK n’est pas chiffré. C’est une **version de test** signée avec la clé de test publique de GagMusic, pas une version Play Store. La signature est identique à celle de la version 0.8.14 : Android peut installer cette mise à jour sans désinstaller l’application et sans effacer ses données.

| Élément | Valeur |
|---|---|
| APK | `GagMusic-0.8.15-debug.apk` |
| Taille APK | 90 509 797 octets |
| SHA-256 APK | `6bdce7b3d501e3a2c2bc33a5b9e3af3102f307424d3192a38dcb84856359ba5f` |
| versionCode / versionName | 31 / 0.8.15 |
| Empreinte SHA-256 du certificat de test | `29:ED:92:05:6F:E6:BB:F5:73:3F:59:D3:74:F0:9F:81:47:29:76:D8:58:25:6B:E6:94:E2:3B:30:9E:CF:D9:D8` |

Vérifiez la somme SHA-256 de l’APK après extraction si vous avez besoin de confirmer son intégrité. Le condensat du ZIP est indiqué dans le guide à côté du ZIP, pas dans le guide embarqué.

## Nouveautés

- **Listening Party** : créer ou rejoindre une session avec un code, discuter par messages et écouter ensemble. Le son du lecteur de l’hôte est capturé directement dans l’application (pas par le micro), encodé en AAC puis transmis aux invités par un relais WebSocket. Le relais retransmet les paquets et ne conserve pas le son.
- **Correctifs AAC / ADTS** : chaque trame transporte son en-tête ; le décodeur invité reçoit aussi sa configuration AAC (`csd-0`) avant lecture.
- **Import / export de l’historique** : fichier JSON depuis Réglages. L’import fusionne les écoutes, ignore les doublons et rapproche les morceaux par métadonnées ; les correspondances ambiguës ou absentes ne sont pas attribuées au hasard. Le fichier est non chiffré.
- **Constellation** : playlists construites par feats, avec branches et toutes les composantes reliées.
- **Hors des Radars** : fenêtre de 30 jours, artistes écoutés les moins présents d’abord, ex æquo conservés.
- **Panorama abandonnée** : elle ne montre plus de carte.

## Vérifications

- CI sur le commit `47cf2bc` : compilation, génération et signature de l’APK réussies ; tests unitaires **522/522**, aucun échec.
- La vérification des sources est verte.
- **À savoir :** les tests instrumentés sur émulateur Android 10 ont échoué sur le commit d’intégration `6e958ad` (run `50109251222`). Leur rapport détaillé n’est pas disponible dans cet environnement ; la cause n’est donc pas confirmée. Ce problème n’empêche pas la compilation de cet APK, mais la vérification sur émulateur n’est pas déclarée verte.

L’historique exporté est un fichier de sauvegarde lisible ; rangez-le dans un emplacement de confiance. Aucune sauvegarde automatique Android de l’application n’est activée.

SHA-256 du ZIP `downloads/GagMusic-0.8.15.zip` :
`20720a51afb1141d98b2df7d2787cf7d6b88700d56cd74baa8f2c58c692beb87`.
