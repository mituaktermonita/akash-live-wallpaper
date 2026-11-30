# Star-catalog options for the Akash astronomy app

**Decision:** use the self-authored fallback described in section 3. Do not vendor HYG v3 (or HYG 4.1) or the Yale Bright Star Catalog into the app by default.
**Research date:** 2026-11-30. All source claims below are tied to the `Sources:` list at the end.

## 1. What was checked

### 1.1 HYG v3 (Hipparcos / Yale / Gliese)

HYG is a combined stellar database maintained by astronexus, hosted on GitHub with a Codeberg mirror.[5][8] The repository's current release is HYG 4.1 at `hyg/CURRENT/hyg_v41.csv`, while the older v2 and v3 releases live in `hyg/v2` and `hyg/v3`.[6][7] The Codeberg mirror describes the catalog as 119,614 stars.[8] Its fields include `hip`, `hd`, `hr`, `gl`, `bf`, J2000 `ra`/`dec`, `proper`, `dist`, `pmra`/`pmdec`, `rv`, `mag`, `absmag`, `spect`, `ci`, Cartesian `x`/`y`/`z` and `vx`/`vy`/`vz`, and IAU proper names.[6]

The licensing is explicit and restrictive. The project README states "This work is licensed under a Creative Commons Attribution-ShareAlike 4.0 International License", and the same file says the older v2/v3 files "have been licensed under Creative Commons BY-SA-2.5".[6] So HYG v3 is CC BY-SA 2.5 and HYG 4.1 is CC BY-SA 4.0.[6]

Consequence for Akash: both licenses are ShareAlike. Redistributing either catalog inside the app requires attribution and obliges a derivative compilation to be licensed under the same ShareAlike terms, which is a poor fit for a catalog we do not intend to put under ShareAlike. That is a licensing constraint, not a technical one — the data files themselves are easy to obtain.[7]

### 1.2 Yale Bright Star Catalog (BSC / BSC5P)

The fifth revised (preliminary) edition is catalogued as `V/50/catalog`, credited to Hoffleit & Warren (1991), and covers stars brighter than visual magnitude 6.5.[9] NASA HEASARC hosts the BSC5P table, adding cross-identifications, UBVRI photometry, MK spectral types, J2000 positions and proper motions, parallaxes and radial velocities.[9][10]

The licensing position is genuinely unclear. HEASARC states: "The HEASARC provides this catalog as a resource to the astronomical community solely for the purposes of scientific research. The HEASARC does not own the copyright and, therefore, does not control the licensing for commercial usage, nor can we clarify its terms of use beyond its usage in scientific research or provide legal advice on intellectual property rights."[9] The same page notes that the last printed (4th) edition is copyright Yale University Observatory and that "it is possible that Yale University Observatory and/or the authors listed in the References section still retain the copyright and intellectual property rights on this 5th edition."[9] NASA's Open Data Portal lists the dataset but supplies no commercial-use grant.[10]

Consequence for Akash: no authoritative source grants clear commercial redistribution rights for BSC5P. The uncertainty is upstream of the host — NASA cannot resolve it.[9]

## 2. Decision

Because both candidate sources carry unresolved or ShareAlike obligations, the default is a self-authored fallback (section 3). This removes third-party data rows from the repository entirely and makes the catalog reproducible from a seed. If legal later clears CC BY-SA for this product, HYG 4.1 may be added behind an opt-in build flag with the attribution and ShareAlike notice required by the README.[6] HYG v3 specifically is not worth adopting: it is an older, smaller release under the same ShareAlike family.[6][7]

## 3. Self-authored fallback specification

### 3.1 Curated bright stars

Hand-curate **120** entries in our own source file. Include all named naked-eye stars and everything down to about V = 3.5. Each row: stable id, J2000 right ascension in degrees, J2000 declination in degrees, visual magnitude, Bayer/Flamsteed label where applicable, common name where applicable, and spectral class. The values are astronomical facts (positions, brightnesses, traditional names), authored fresh in this repository; no row is copied or derived from an HYG or BSC data file.

### 3.2 Deterministic procedural faint stars

Generate the remaining entries locally, with no input data:

- PRNG: `mulberry32`, seeded with `AKASH_SEED = 0x416B6173` (ASCII "Akas"). Fixed seed and fixed draw order make the result byte-reproducible.
- Per star draw four doubles `u1..u4` in `[0,1)`.
- Right ascension: `ra = 360 * u1` degrees.
- Declination: `dec = degrees(asin(2*u2 - 1))`, which is uniform on the sphere rather than uniform in declination.
- Magnitude: inverse CDF of the cumulative count relation `N(<m) ∝ 10^(0.6*m)`, clipped to `[3.5, 9.0]`, using `u3`.
- Spectral class: sample from a fixed weight table using `u4`; derive B−V from a fixed per-class lookup. No proper names are assigned to procedural stars.
- Emit RA/Dec/magnitude rounded to 6 decimals to avoid platform-dependent float formatting.

### 3.3 Target count

**6,000 stars total: 120 curated bright + 5,880 procedural faint** (visual magnitude 3.5 to 9.0). This is dense enough for a convincing naked-eye and binocular sky, stays near 450 KB as compact JSON (roughly 200 KB gzipped), and keeps mobile startup cheap. The count is a single constant: raising it appends more procedural stars without changing the first 5,880, because the seed and draw order are fixed.

### 3.4 Guardrails and verification

- No HYG or BSC row enters the repository; the generator script is the sole source of procedural stars.
- The generated file carries a header stating that it is self-authored and seed-deterministic.
- Tests: regenerate and compare SHA-256; assert exactly 6,000 rows, unique ids, RA in `[0,360)`, Dec in `[-90,90]`, magnitudes in `[−1.5, 9.0]`, and that the 120 curated ids are present.
- If a future build enables an official catalog, keep it behind an explicit opt-in flag and ship the license text alongside it.

## Sources

[5] https://github.com/astronexus/HYG-Database — astronexus HYG-Database GitHub
[6] https://github.com/astronexus/HYG-Database/blob/main/hyg/README.md — HYG README: versions and licensing
[7] https://github.com/astronexus/HYG-Database/tree/main/hyg/v3 — HYG v3 directory
[8] https://codeberg.org/astronexus/hyg — HYG Codeberg mirror (119,614 stars)
[9] https://heasarc.gsfc.nasa.gov/w3browse/star-catalog/bsc5p.html — NASA HEASARC BSC5P Bright Star Catalog
[10] https://data.nasa.gov/dataset/bright-star-catalog — NASA Open Data Portal Bright Star Catalog
