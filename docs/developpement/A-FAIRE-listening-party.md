# Listening Party : à faire

Noté le 28/12/2026. Les quatre points sont codés le même jour ; **aucun n'est encore essayé sur de vrais téléphones**.
Le relais (`server/`) doit être redéployé pour que la reconnexion fonctionne.

1. **Hôte verrouillé** : les invités peuvent garder l'ancien titre, l'ancienne pochette et les anciennes paroles
   (déduit du code, non testé). Envoyer ces informations hors de l'écran.
2. **Coupure réseau** : la session se ferme au lieu de se reconnecter.
3. **Invité hors de l'application** : le son peut s'arrêter, faute de lecture en arrière-plan.
4. **Données mobiles** : ajouter un choix de qualité 128 ou 256 kbit/s, avec **128 par défaut**
   (aujourd'hui 256, voir `AndroidPartyAudio` et `AacEncoder`).

## Ce qui a été fait

1. L'envoi part du `PartyViewModel` (`followHost`, `HostFeed.kt`), plus de l'écran.
2. Reconnexion pendant 80 s ; le relais garde la place 90 s (`resume`, jeton). L'invité relance son lecteur au retour.
3. `PartyService` : service de premier plan (notification, verrous processeur et Wi-Fi) pendant toute la session.
4. Choix 128 / 256 kbit/s sous le bouton « Créer la session », 128 par défaut (Terrain d'Entente compris).
