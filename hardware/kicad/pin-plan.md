# ESP32-S3 pin plan

Module: ESP32-S3-WROOM-1-N8R8. Not usable: GPIO35–37 (octal PSRAM), GPIO26–32
(flash/PSRAM, not on the module pads). Avoid for I/O: GPIO0, 3, 45, 46 (strapping).
Analog inputs on ADC1 only (GPIO1–10).

Display pins must match `firmware/src/config.h`.

| GPIO | Net | Connects to | Direction | Notes |
|---|---|---|---|---|
| | | | | |
