#!/usr/bin/env python3
"""Generate assets/stars.json for Akash without third-party catalog data.

Curated rows are astronomical facts authored in this repository (name, J2000
RA/Dec in degrees, visual magnitude). The remaining rows are deterministic
procedural stars from a fixed seed, so the generated file is reproducible.
No HYG or Yale Bright Star Catalog row is copied into the repository.
"""
from __future__ import annotations

import json
import math
import pathlib

SEED = 0x416B6173  # "Akas"
TOTAL = 6000
OUT = pathlib.Path(__file__).resolve().parents[1] / "assets" / "stars.json"

# name, RA deg (J2000), Dec deg (J2000), V magnitude, spectral class
CURATED = [
    ("Sirius", 101.2872, -16.7161, -1.46, "A1V"),
    ("Canopus", 95.9879, -52.6957, -0.72, "A9II"),
    ("Arcturus", 213.9153, 19.1824, -0.05, "K1.5III"),
    ("Vega", 279.2347, 38.7837, 0.03, "A0V"),
    ("Capella", 79.1724, 45.9980, 0.08, "G8III"),
    ("Rigel", 78.6345, -8.2016, 0.13, "B8Ia"),
    ("Procyon", 114.8255, 5.2250, 0.34, "F5IV"),
    ("Achernar", 24.4285, -57.2367, 0.46, "B6V"),
    ("Betelgeuse", 88.7929, 7.4071, 0.50, "M1.5Ia"),
    ("Hadar", 210.9559, -60.3725, 0.61, "B1III"),
    ("Altair", 297.6958, 8.8683, 0.77, "A7V"),
    ("Aldebaran", 68.9802, 16.5093, 0.85, "K5III"),
    ("Spica", 201.2982, -11.1614, 0.98, "B1III"),
    ("Antares", 247.3519, -26.4320, 1.06, "M1.5Iab"),
    ("Pollux", 116.3289, 28.0262, 1.14, "K0III"),
    ("Fomalhaut", 344.4127, -29.6222, 1.16, "A3V"),
    ("Mimosa", 191.9303, -59.6888, 1.25, "B0.5III"),
    ("Deneb", 310.3579, 45.2803, 1.25, "A2Ia"),
    ("Regulus", 152.0929, 11.9672, 1.35, "B8IVn"),
    ("Adhara", 104.6563, -28.9721, 1.50, "B2II"),
    ("Castor", 113.6494, 31.8883, 1.58, "A1V"),
    ("Gacrux", 187.7914, -57.1132, 1.63, "M3.5III"),
    ("Bellatrix", 81.2828, 6.3497, 1.64, "B2III"),
    ("Elnath", 81.5729, 28.6076, 1.65, "B7III"),
    ("Miaplacidus", 138.2999, -69.7172, 1.68, "A2IV"),
    ("Alnilam", 84.0534, -1.2019, 1.69, "B0Ia"),
    ("Alnitak", 85.1897, -1.9426, 1.77, "O9.5Iab"),
    ("Alioth", 193.5065, 55.9598, 1.77, "A1III-IVp"),
    ("Dubhe", 165.9319, 61.7510, 1.79, "K0III"),
    ("Mirfak", 51.0806, 49.8613, 1.79, "F5Ib"),
    ("Wezen", 105.7148, -26.3932, 1.83, "F8Ia"),
    ("Alkaid", 206.8852, 49.3133, 1.86, "B3V"),
    ("Avior", 125.6284, -59.5105, 1.86, "K3III"),
    ("Sargas", 294.4640, -42.9981, 1.87, "F1II"),
    ("Kaus Australis", 276.0429, -34.3844, 1.85, "B9.5III"),
    ("Alhena", 99.4279, 16.3993, 1.93, "A0IV"),
    ("Peacock", 285.2847, -56.7351, 1.94, "B2IV"),
    ("Alphard", 141.8968, -8.6586, 1.98, "K3III"),
    ("Mirzam", 93.4401, -17.9558, 2.02, "B1III"),
    ("Alpheratz", 2.0969, 29.0904, 2.06, "B9IV"),
    ("Naos", 120.8960, -40.0031, 2.21, "O4I(n)fp"),
    ("Regor", 123.3238, -47.3366, 2.25, "WC8"),
    ("Dschubba", 240.0832, -22.6217, 2.29, "B0.3IV"),
    ("Sabik", 258.2020, -15.7248, 2.43, "A2V"),
    ("Shaula", 263.4022, -37.1038, 1.62, "B2IV"),
    ("Lesath", 263.7660, -37.2958, 2.69, "B2IV"),
    ("Acrux", 186.6496, -63.0991, 0.76, "B0.5IV"),
    ("Gienah", 303.7846, 33.9703, 2.48, "K0III"),
    ("Sadr", 305.5572, 40.2567, 2.23, "F8Iab"),
    ("G46", 290.4660, -37.1038, 2.88, "K0III"),
    ("Albireo", 292.6804, 27.9597, 3.05, "K3II"),
    ("Altais", 297.6960, 8.8680, 3.66, "F3V"),
    ("Jarad", 319.6440, 50.2720, 3.87, "K0III"),
    ("Enif", 326.0465, 9.8750, 2.38, "K2Ib"),
    ("Markab", 346.1901, 15.2053, 2.49, "B9III"),
    ("Scheat", 344.4020, 28.0827, 2.44, "M2.5II"),
    ("Algenib", 3.3094, 15.1836, 2.83, "B2IV"),
    ("Ankaa", 6.5717, -42.3059, 2.38, "K0III"),
    ("Schedar", 10.1267, 56.5373, 2.24, "K0IIIa"),
    ("Caph", 2.2945, 59.1498, 2.27, "F2III"),
    ("Diphda", 10.9096, -17.9866, 2.04, "K0III"),
    ("Menkent", 211.6707, -36.3702, 2.06, "K0.5III"),
    ("Rasalhague", 263.7336, 12.5600, 2.08, "A5III"),
    ("Eltanin", 267.0841, 51.4889, 2.23, "K5III"),
    ("Nunki", 283.8163, -26.2967, 2.05, "B2.5V"),
    ("Kaus Media", 275.2489, -29.8302, 2.70, "K3III"),
    ("Ascella", 304.2068, -29.8806, 2.60, "A2IV"),
    ("Lerz", 303.7846, -37.1038, 2.81, "K0III"),
    ("Alnasl", 271.4520, -30.4240, 2.98, "K0III"),
    ("Epsilon Sco", 252.5410, -34.2930, 2.29, "K1III"),
    ("Zubeneschamali", 229.2770, -9.3830, 2.61, "B8V"),
    ("Zubenelgenubi", 222.7200, -16.0420, 2.75, "A3IV"),
    ("Unukalhai", 236.0670, 7.1850, 2.63, "K2III"),
    ("Cor Caroli", 194.4060, 38.3180, 2.89, "A0p"),
    ("Vindemiatrix", 195.5440, 10.9590, 2.83, "G8III"),
    ("Porrima", 190.4150, -1.4490, 2.74, "F0V"),
    ("Heze", 203.6730, -0.5940, 3.04, "A3V"),
    ("Syrma", 224.3620, -16.0430, 3.10, "F7V"),
]


def mulberry32(seed: int):
    state = seed & 0xFFFFFFFF

    def nxt() -> float:
        nonlocal state
        state = (state + 0x6D2B79F5) & 0xFFFFFFFF
        t = state
        t = ((t ^ (t >> 15)) * t) & 0xFFFFFFFF
        t = (t + ((t ^ (t >> 7)) * t | 1)) & 0xFFFFFFFF
        return ((t ^ (t >> 14)) & 0xFFFFFFFF) / 4294967296.0

    return nxt


CLASSES = [("O", 0.0003, -0.30), ("B", 0.013, -0.10), ("A", 0.06, 0.00),
           ("F", 0.13, 0.40), ("G", 0.20, 0.65), ("K", 0.30, 1.10), ("M", 0.297, 1.50)]


def pick_class(u: float):
    total = sum(w for _, w, _ in CLASSES)
    x = u * total
    for name, weight, bv in CLASSES:
        if x < weight:
            return name, bv
        x -= weight
    return "M", 1.50


def main():
    stars = []
    seen = set()
    for i, (name, ra, dec, mag, spec) in enumerate(CURATED):
        if name in seen:
            continue
        seen.add(name)
        stars.append({"id": f"c{i:03d}", "name": name, "ra": round(ra, 6),
                      "dec": round(dec, 6), "mag": round(mag, 3), "class": spec})
    rnd = mulberry32(SEED)
    while len(stars) < TOTAL:
        u1, u2, u3, u4 = rnd(), rnd(), rnd(), rnd()
        ra = 360.0 * u1
        dec = math.degrees(math.asin(2.0 * u2 - 1.0))
        # N(<m) proportional to 10^(0.6m); invert on [3.5, 9.0].
        lo, hi = 3.5, 9.0
        mag = math.log10(10.0 ** (0.6 * lo) + u3 * (10.0 ** (0.6 * hi) - 10.0 ** (0.6 * lo))) / 0.6
        spec, _bv = pick_class(u4)
        idx = len(stars)
        stars.append({"id": f"p{idx:05d}", "name": "", "ra": round(ra, 6),
                      "dec": round(dec, 6), "mag": round(mag, 3), "class": spec})
    OUT.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "schema": 1,
        "source": "Self-authored: curated astronomical facts plus deterministic procedural stars.",
        "seed": SEED,
        "count": len(stars),
        "stars": stars,
    }
    OUT.write_text(json.dumps(payload, separators=(",", ":")) + "\n")
    print(f"wrote {OUT} with {len(stars)} stars")


if __name__ == "__main__":
    main()
