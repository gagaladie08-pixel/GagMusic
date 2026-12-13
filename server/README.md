# Relais GagMusic

Petit serveur qui retransmet le son de l'hôte d'une Listening Party aux invités.
Il ne décode et ne garde aucun son : il copie les trames reçues de l'hôte vers les invités.

## Lancer en local

```
cd server
npm install
npm test      # 13 tests
npm start     # écoute sur le port 8080 (variable PORT pour en changer)
```

## Protocole (WebSocket)

| Sens | Message | Rôle |
|---|---|---|
| client → serveur | `{"t":"create","name":"Awa"}` | l'hôte crée une session |
| client → serveur | `{"t":"join","code":"ABC23","name":"Bob"}` | un invité rejoint |
| client → serveur | `{"t":"ping","c":123}` | mesure du décalage d'horloge |
| serveur → client | `created`, `joined`, `members`, `ended`, `pong` | état de la session |
| serveur → client | `{"t":"error","reason":"bad_code" \| "not_found" \| "full" \| "busy" \| "bad_request"}` | refus |
| hôte → serveur | binaire : trames AAC (ADTS) | le son |
| serveur → invités | binaire : `[8 o. heure serveur ms][4 o. n° de trame][trames ADTS]` | le son, daté |

Limites : 5 personnes par session, 200 sessions, coupure après 5 codes faux de suite,
un invité trop lent saute des trames au lieu de ralentir les autres.
