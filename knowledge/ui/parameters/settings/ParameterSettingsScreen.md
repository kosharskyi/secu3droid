## Keep the draft separate from the committed density pair

The preferences stream can publish the committed pair before the save call returns. Keep the two text buffers saveable across recreation and compare their parsed values with the pair. Formatting changes such as 0,710 and 0.71 are equivalent. A failed parse still represents a draft that needs exit confirmation.

## Successful save owns the navigation pop

Both save buttons use the same callback. The route pops only after the ViewModel reports success. Keep Back blocked through the saved state until that pop so a second press cannot also leave the selected parameter tab.
