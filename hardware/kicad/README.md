# KiCad — Hunter Tripper pod PCB

Full custom board: ESP32-S3-WROOM-1-N8R8, protected 12 V input, USB-C, GC9A01
display header. Designed now; fabricated only after `docs/bench-test.md` and the
sunlight test have run.

| Path | Contents |
|---|---|
| `hunter-tripper/` | KiCad project (`.kicad_pro`, `.kicad_sch`, `.kicad_pcb`) |
| `pin-plan.md` | every ESP32-S3 GPIO used, and why; check before drawing |
| `lib/symbols/` | project symbol library (`hunter-tripper.kicad_sym`) |
| `lib/hunter-tripper.pretty/` | project footprints |
| `lib/3dmodels/` | STEP models for parts without a stock model |
| `fab/` | Gerbers, drill, BOM and placement files, one subfolder per ordered revision |

Add the project libraries in KiCad with paths relative to the project
(`${KIPRJMOD}/../lib/...`), so the project opens on any machine.
