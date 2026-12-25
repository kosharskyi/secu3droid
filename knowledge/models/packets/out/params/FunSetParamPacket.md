## TPS gradients use twice the TPS physical multiplier

Both directions use `128 * (64 * 2) * 0.0025`; using `64 * 64` on write amplifies the TPS gradient by 32 even when another Functions setting was edited. Incoming FUNSET adds a read-only TPS ADC word after the MAF constant, so an outgoing payload is not directly an incoming test fixture.

## Signed calibration half-counts round away from zero

The MAP, MAP2, TPS, GPS, FPS, and APPS1 calibration offset and gradient words are signed. Use `protocolRoundToInt` for all twelve words so negative half-counts round away from zero, symmetrically with positive ones. Keep each field's existing multiplier and ordering, including the distinct TPS gradient scale.

Pressure calculator validation shares the MAP, MAP2, GPS, and FPS encoding scale with `pack()`. Check the scaled values before rounding because even finite input can overflow during scaling. The calculator rejects a slope that encodes to zero.

## APPS1 raw is the final known read-only word

FUNSET includes an unsigned 16-bit APPS1 ADC voltage after the APPS1 gradient. It is read-only telemetry used for learning and must not be resent; only bytes after this word are unknown extensions to preserve.

## TPS raw is signed while APPS1 raw is unsigned

The TPS ADC learning word after the MAF constant is a signed 16-bit voltage count; APPS1 raw at the end is an unsigned 16-bit count. Preserve this difference when decoding high-bit samples. APPS1 learning checks signed coefficient words using `APPS_MULT * 2`, the same factor as the outgoing APPS1 gradient.

## GAS_V_UNI raw code 6 remains distinct from disabled

The receive contract preserves raw selector codes, including unknown value `6`; only a deliberate UI choice maps the displayed `no` option to wire code `15`. Do not normalize raw `6` in `pack()`, because editing another field must preserve it.

## The MAF load constant retains all 32 unsigned bits

Keep the incoming word exact through the packet and the Functions edit snapshot. A signed conversion makes high-bit words negative, and a Float can round away low bits on an unrelated edit. For a wire packet, truncate the newly calculated value toward zero before serializing the low 32 bits. FLASH uses the rounded value from Manager instead. Both paths share the signed curve encoders.
