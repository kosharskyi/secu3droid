## FLASH writes stop before the boot section

For ATmega1284 the loader reads 512 pages of 256 bytes and writes only pages 0 through 503. Commands use three uppercase hexadecimal page digits. A successful page reply contains an XOR checksum of the binary page.

## Exiting the loader starts the application

Send the exit command only on an explicit successful operation. Closing the USB port after an error leaves the loader running. The caller must verify written pages before requesting exit.

## The loader has a separate byte protocol

Enter through a checksum-valid ECU firmware response and the exact boot confirmation. The boot loader uses raw ASCII responses at 115200 8N1. The signature identifies the loader family and does not identify the MCU.

## Only complete checksum mismatches can be retried

A full page reply with a valid hex checksum that differs from the page XOR can be retried twice, with 100 ms between attempts. A timeout, malformed reply, or trailing bytes makes the session unusable because replies have no transaction identifier. A successful exit also ends the session.

## Firmware USB owns the port independently

The connection opens the shared serial transport for the duration of the operation. A watchdog interrupts a stalled open, including on cancellation. The normal ECU connection manager and packet streams are not used. The caller must keep exclusive ownership until the operation returns.
