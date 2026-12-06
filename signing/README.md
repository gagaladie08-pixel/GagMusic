# Clé de signature **de test** — publique, volontairement versionnée

`gagmusic-test.p12` n'est **pas** un secret. Elle sert uniquement à ce que deux
compilations successives de GagMusic aient **la même signature**, sinon Android
refuse la mise à jour :

```
INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match
```

C'est exactement ce qui se passait avant : Android Gradle Plugin générait une clé
debug neuve sur chaque runner GitHub, donc chaque APK était signé différemment.

| | |
|---|---|
| Fichier | `gagmusic-test.p12` (PKCS12) |
| Alias | `gagmusic-test` |
| Mot de passe du magasin et de la clé | `gagmusic-test` |
| Sujet | `CN=GagMusic Test Key, O=GagMusic, OU=Test Build (public), C=BF` |
| Validité | 6 décembre 2026 → 28 novembre 2056 |
| Empreinte SHA-256 | `29:ED:92:05:6F:E6:BB:F5:73:3F:59:D3:74:F0:9F:81:47:29:76:D8:58:25:6B:E6:94:E2:3B:30:9E:CF:D9:D8` |

## Ce que cette clé ne protège pas

Rien. Elle est dans un dépôt public : **n'importe qui peut produire un APK signé
avec elle**. C'est acceptable pour une version de test, jamais pour une version de
production.

Si GagMusic devait être publié sur un store, il faudra une clé **privée distincte**,
stockée hors du dépôt (secret de CI, coffre), et la production ne devra pas réutiliser
cette clé de test — sinon elle hériterait de son absence de confidentialité.

## Pourquoi `private-signing/` reste ignoré

`.gitignore` ignore `*.p12`, `*.keystore` et `private-signing/`, avec une exception
explicite pour ce seul fichier de test. Les clés réelles restent donc dehors par
défaut : on ne peut pas les committer par accident.
