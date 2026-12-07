#!/usr/bin/env python3
"""Recolle l'APK GagMusic 0.5.3 depuis ses cinq morceaux et vérifie l'empreinte.

Usage : placer les cinq fichiers *.part00N dans ce dossier, puis
    python3 recolle.py

Aucune dépendance : uniquement la bibliothèque standard de Python 3.
Le script refuse de produire un APK dont l'empreinte ne correspond pas.
"""
import hashlib
import pathlib
import sys

NAME = "GagMusic-0.5.3-debug.apk"
PARTS = 5
EXPECTED_SHA256 = "80240b00675c8c4623d1c6a037e85e11fcf06ec02b4fd798e58295e44fc9e1b3"
EXPECTED_BYTES = 89_917_686
# Empreintes des morceaux tels que la CI les a publiés : une erreur de téléchargement
# est signalée avant même la reconstitution, avec le morceau fautif par son nom.
PART_SHA256 = {
    1: "9d3cb83cbd84a2d2c35eeafe23e5cac1ed599e11149421f792f21e4ae4f26281",
    2: "392349bc9b8aacf0b4da4a6827b5d61950ab634e857b77c9fba9e07b16848a0b",
    3: "92d2a03a3cdf4c0d6b559138a02ba2b7002edd1b68e79a780a546587acb5a7b5",
    4: "c3234c6943c3fe22e80c3e539844d337a838a5f89d0048e60221fbbab8ebaf26",
    5: "7090e61acb21275951d496d347c3bd85d82fd9ef9c2280c0c9f5c2551c3789c1",
}


def main() -> int:
    here = pathlib.Path(__file__).resolve().parent
    pieces, problems = [], []
    for index in range(1, PARTS + 1):
        # Accepte les deux formes de nom que GitHub peut produire ("part001" ou "part-001").
        candidates = sorted(here.glob(f"*part{index:03d}")) + sorted(here.glob(f"*part-{index:03d}"))
        if not candidates:
            problems.append(f"morceau {index}/{PARTS} introuvable dans {here}")
            continue
        data = candidates[0].read_bytes()
        digest = hashlib.sha256(data).hexdigest()
        if digest != PART_SHA256[index]:
            problems.append(
                f"{candidates[0].name} est incomplet ou altéré\n"
                f"    attendu {PART_SHA256[index]}\n"
                f"    obtenu  {digest}\n"
                f"    ({len(data)} octets ; retéléchargez ce fichier)"
            )
            continue
        pieces.append(data)
    if problems:
        print("Recollage impossible :\n", file=sys.stderr)
        for line in problems:
            print("  - " + line, file=sys.stderr)
        return 1
    apk = b"".join(pieces)
    digest = hashlib.sha256(apk).hexdigest()
    if len(apk) != EXPECTED_BYTES or digest != EXPECTED_SHA256:
        print(
            f"APK reconstitué mais inattendu : {len(apk)} octets, SHA-256 {digest}\n"
            "Ne l'installez pas : un morceau ne vient pas de la bonne compilation.",
            file=sys.stderr,
        )
        return 1
    target = here / NAME
    target.write_bytes(apk)
    print(f"OK — {target}")
    print(f"     {len(apk)} octets, SHA-256 {digest}")
    print("     Signature : CN=GagMusic Test Key (identique à la 0.5.2).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
