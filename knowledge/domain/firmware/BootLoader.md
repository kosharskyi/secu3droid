## FLASH writes stop before the boot section

For ATmega1284 the loader reads 512 pages of 256 bytes and writes only pages 0 through 503. Commands use three uppercase hexadecimal page digits. A successful page reply contains an XOR checksum of the binary page.

## Exiting the loader starts the application

Send the exit command only on an explicit successful operation. Closing the USB port after an error leaves the loader running. Each written page must receive a matching XOR reply before the one software exit request. A manual session always leaves the loader running.

## The loader has a separate byte protocol

Enter through a checksum-valid ECU firmware response and the exact boot confirmation. The boot loader uses raw ASCII responses at 115200 8N1. The signature identifies the loader family and does not identify the MCU.

## FLASH retries require a complete checksum mismatch

A full page reply with a valid hex checksum that differs from the page XOR can be retried twice, with 100 ms between attempts. A timeout, malformed reply, or trailing bytes makes the session unusable because replies have no transaction identifier. A successful exit also ends the session.

## EEPROM protocol detection must never modify data

Probe with `!Y00` for each transfer, even if the loader signature is absent. A valid block is already the first 32 bytes of a dump. A write still starts at `!Z00`. Loader 1.9 replies with exactly `<?` for the unsupported command and can proceed directly to `!J` or `!W`. USB may split the two bytes or deliver trailing garbage separately.

## A failed EEPROM probe alone cannot authorize a classic write

Only complete XOR mismatches and total silence before the opening marker of `!Y00` or `!J` allow up to three attempts, one second apart. If the probe exhausts these attempts, require a complete checksum-valid `!J` before sending `!W`. After three complete mismatches on a later block, restart the entire transfer in classic mode from address zero. A partial, malformed, extra or missing write reply or a transport failure ends the session without retry, fallback or exit.

## Classic EEPROM progress is provisional until the final XOR

Manager waits 8 ms after each ASCII character of `!W`, including the second digit of each byte. The 4096-byte image takes at least 65.536 seconds to send. Block writes instead wait 128 ms per 32-byte payload. Block progress counts verified replies. Classic progress can reach 4096 bytes before the only checksum arrives and can return to zero on a retry.

## Firmware USB owns the port independently

The connection opens the shared serial transport for the duration of the operation. A watchdog interrupts a stalled open, including on cancellation. The normal ECU connection manager and packet streams are not used. The caller must keep exclusive ownership until the operation returns.

## A manually started loader must remain running

Manager skips both software entry and exit when BL is started manually. A valid BL_MANSTART notification can identify this mode during software bootstrap, but it is sent once at power-on and may be missed. The explicit manual option is required for that case. The loader signature does not identify the MCU.

## Manual reads start directly with the requested operation

Manager can read FLASH without requesting the boot signature. A manual session therefore starts with the page command, even if a signature cannot be read. The information action explicitly requests the signature once. Software sessions verify the MCU platform from the normal firmware response. Both modes request the signature only when the information action is selected. The signature must contain printable text.

## The software entry acknowledgement can take eight seconds

The firmware-info wait and boot confirmation have different deadlines. Manager waits 100 ms after the entry command, allows eight seconds for confirmation and waits another 100 ms after confirmation.
