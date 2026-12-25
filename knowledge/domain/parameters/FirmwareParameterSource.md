## A page packet expires independently of the document draft

Pause, rotation and navigation to fuel settings can all retire the mutable page packet. Keep the accepted raw edits through those transitions and decode a fresh packet on reactivation. Reject callbacks from an earlier packet even if the document revision still matches. Applying the draft freezes admission until the editor operation finishes.

## Starter fields in FLASH use AVR offsets and Manager rounding

Read and write typed members directly. An ECU frame has a descriptor, different endianness and lossy conversions. Compare with the decoded draft before encoding fields and mask only the two defined start flags. For ATmega1284 the prime pulse count is rounded after multiplying milliseconds by 1000 and dividing by 3.2. Reversing the arithmetic can change a half-count tie.

## Fan frequency is a lossy view of a period

Both 10000 and 10082 encode 52 Hz. Compare the frequency with the current draft first. On an explicit return to the saved frequency, restore the exact saved word even across separate visits to the parameters screen. A zero period retains the Android packet's saturated frequency and must survive unrelated edits. For conditioner and knock voltage, divide by 0.0025f as in Manager. Multiplication by 400 can change the rounded count.

## FLASH and ECU frames disagree on some high bits

The dead band MINEFR and differential coefficient IDL_REG_D are signed words in FLASH. HALL_DEGREES_BTDC is unsigned, unlike HALL_WND_WIDTH. The crank sensor control accepts finite Hall and MTTF inputs beyond the UI limits and publishes them before admission. Reject an unrepresentable value before changing any bytes and reload the accepted page so the next edit cannot carry the rejected value.

## Function names and engine geometry come from the working revision

The first four choices are FLASH table names, including on carburetor builds. Empty or space-only names become `<no name>`. Manager appends `eeprom_set1` as index 4 without reading EEPROM. Refresh the cylinder count from the shared parameter draft when entering Functions so MAF uses the latest accepted CKPS edit. Only the low nibble of LOAD_SRC_CFG belongs to this page.

## Zero periods have different meanings in the three controls

The fan uses a saturated integer, both auxiliary PWM channels use 5000 Hz, and VSS uses zero to avoid an undefined reciprocal. Preserve the exact saved period on return to a previously displayed integer. A raw zero or an unsupported loaded value must survive changes to other fields.

## Restoring an ADC setting requires comparing discrete corrections

The saved offset may contain a fraction of an ADC step. A mode change followed by leaving the page can lose that fraction on re-read. Compare corrections in ADC counts before restoring the saved word. Manager displays zero for TPS and auxiliary inputs with a zero factor in both modes. When a nonzero factor reactivates one of those inputs, encode its visible correction so an old hidden offset cannot become active.

## Choke and Starter share the cold crank-to-run time

Both pages read and update INJ_CRANKTORUN_TIME in the same draft. Carburetor builds edit it in Choke, injection builds in Starter. INJ_CRANKTORUN_TIME1 is a separate hot value. The Gas Dose stoichiometric ratio similarly shares GD_LAMBDA_STOICHVAL with Lambda.

## Gas dose has a full byte for maximum frequency at initialization

The Android switch treats every nonzero GD_MAXFREQINIT byte as enabled. Preserve the saved nonzero byte when returning to the enabled state, including after reopening parameters.

## DBW availability in FLASH uses the Manager default

The image has no electronic throttle option bit. Allow editing on non-SECU3T builds without the live probe. ETC_IDLEADD_MAX is a signed little-endian word. The following word belongs to an unrelated regulator.

## Restoring the last injector input can happen on a different page

Compare encoded inputs against the saved or imported reference. MAFLOAD depends on per-cylinder displacement and CKPS cylinders. SD additionally depends on the corresponding flow and configuration byte. The per-bank MAF constant is independent of displacement. On a CKPS-only undo, restore the exact coefficients together only if all inputs match. Restoring just one bank before the next calculation can leave coefficients for two different cylinder counts.

## MAF confirmation can leave the per-cylinder word unchanged

Without injection, changing from four to six cylinders at 0.375 L each leaves the Q14 word unchanged. Confirming 2.25 L in Functions must still update MAFLOAD. Selecting the load source or dismissing the editor alone must preserve the original value.

## FLASH injection minimum widths occupy distinct bytes

Bank zero occupies the low byte of the shared pulse-width model. Treat both FLASH fields separately. The signed timing words have 1/16-degree resolution and speed words use signed 3.2 µs counts. Timing map references and map display conventions have no effect on stored fractional words unless the corresponding value is explicitly changed.
