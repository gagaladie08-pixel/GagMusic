# Relais GagMusic

Petit serveur qui retransmet le son de l'hôte d'une Listening Party aux invités.
Il ne décode et ne garde aucun son : il copie les trames reçues de l'hôte vers les invités.

## Lancer en local

```
cd server
npm install
npm test      # 31 tests
npm start     # écoute sur le port 8080 (variable PORT pour en changer)
```

## Protocole (WebSocket)

| Sens | Message | Rôle |
|---|---|---|
| client → serveur | `{"t":"create","name":"Awa","password":"…"}` | l'hôte crée une session (mot de passe facultatif) |
| client → serveur | `{"t":"join","code":"ABC23","name":"Bob","password":"…"}` | un invité rejoint |
| hôte → serveur | `{"t":"track",…}` · `{"t":"playback",…}` | le morceau en cours (titre, pochette, paroles) et l'état du lecteur |
| serveur → invités | `track`, `playback` datés (`s`) | un nouvel arrivant reçoit les derniers |
| tout membre → serveur | `{"t":"chat","text":"…"}` | un message écrit (500 caractères max, espaces nettoyés) |
| serveur → tous | `{"t":"chat","n":…,"from":…,"name":…,"text":…,"s":…}` | envoyé à tous sans délai, expéditeur compris ; le nom et l'identifiant sont ceux du serveur, jamais ceux du message ; 5 messages par 5 s et par personne, au-delà ils sont ignorés ; les 30 derniers sont rejoués à un nouvel arrivant |
| client → serveur | `{"t":"ping","c":123}` | mesure du décalage d'horloge |
| serveur → client | `created`, `joined`, `members`, `ended`, `pong` | état de la session |
| serveur → client | `{"t":"error","reason":"bad_code" \| "not_found" \| "full" \| "wrong_password" \| "busy" \| "bad_request"}` | refus |
| hôte → serveur | binaire : trames AAC (ADTS) | le son |
| serveur → invités | binaire : `[8 o. heure serveur ms][4 o. n° de trame][trames ADTS]` | le son, daté |

Limites : 5 personnes par session, 200 sessions, coupure après 5 codes faux de suite,
un invité trop lent saute des trames au lieu de ralentir les autres.
