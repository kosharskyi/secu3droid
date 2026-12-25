## Manager VE maps use 12-bit packed cells in wire order

The ATmega1284 Manager flash image contains four 16×16 VE maps at offsets 117955, 120788, 123621, and 126454; its EEPROM image contains one at offset 907. Each adjacent pair occupies three bytes, low cell first. LTFT corrections are applied to the same 256-cell row-major order. Updating a VE map requires refreshing the enclosing image CRC while preserving every other byte.

## LTFT requires fuel injection even for a valid FLASH image

After [shared FLASH validation](../firmware/FirmwareImage.md), LTFT requires bit 28 of the firmware configuration. EEPROM uses raw BIN only and needs the trailing `1284` marker and separate parameter and table CRCs.

## LTFT detects the image type after reading

The shared bounded reader must allow the full HEX limit here. The selected document can contain FLASH or EEPROM and only the LTFT parser checks whether the contents are editable.

## LTFT keeps its own name trimming and injection checks

The shared FLASH decoder also serves Functions on carburetor images. LTFT still requires fuel injection for FLASH, trims both FLASH and EEPROM names, and offers only sets physically present in the selected file.
