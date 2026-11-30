# Tools

## Reference vectors

`generate_vectors.js` uses a pinned version of `astronomy-engine` (npm, MIT) to
generate `test_vectors.json`. Kotlin JUnit tests and Dart tests both consume
that file; no test compares our formulas against our own output.

```bash
mkdir -p /tmp/akash-vectors && cd /tmp/akash-vectors
npm init -y && npm install astronomy-engine@2.1.19
node /path/to/akash/tools/generate_vectors.js
```

## Star catalog

`generate_stars.py` writes `assets/stars.json`. It uses no third-party catalog:
72 curated naked-eye stars authored here plus deterministic procedural stars
from a fixed seed, for 6,000 entries total. See `research/stars.md` for the
licensing decision behind this approach.

```bash
python3 tools/generate_stars.py
```
