## Measure each row at its actual column widths

With weighted cards, FlowRow.fillMaxRowHeight() added 20 dp of unused height per row in an 820 × 384 dp Ukrainian window. A Row using IntrinsicSize.Min measures wrapped labels at the allocated widths and lets the duration card match its neighbors without a placeholder unit.

## Scale units with the numeric reading

Compose auto-sizing changes the base font of the annotated reading. Keep the unit span in em so it shrinks with the value in narrow cards. An absolute sp span can consume most of the available width for localized consumption units.
