## Pin hints describe the hardware even when editing is disabled

ADD_O2 denotes ignition output 6 on SECU-3T and an auxiliary output on SECU-3i. Only the former carries the PWM inversion hint. Keep the chip requirements for ADD_I4–8 readable outside disabled controls. The hints never determine editability or change CKPS and knock settings.

## Follow the firmware for stepper signal names

Manager’s ioremap-en.txt and Russian glossary swap the descriptions of SM_DIR/SM_STP and GD_DIR/GD_STP. The firmware sets direction on DIR and pulses STP in smcontrol.c, gdcontrol.c and vstimer.c.

## Keep the guide scroll state in the route composition

The dialog has its own saveable state registry and resource context. Remembering scroll inside its content loses the reading position in the route restoration test. Use the calling screen’s resources so the dialog also follows a locale override.
