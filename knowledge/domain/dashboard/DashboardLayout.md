## A readout has three independent sensor bindings

The caption, value and unit resolve their own sensor even when they share a parent. Set all three during creation. The group has no sensor binding to inherit, and editing one child later must leave its siblings alone.

## A condition and a numeric gauge can coexist

An element can use a gauge for its value and a separate source for visibility and color. The indicator and system warning are mutually exclusive alternatives for that second source. Clearing the condition must preserve the numeric gauge.

## Sibling layers can occupy nonconsecutive slots

The document interleaves groups, children and other roots in one list. Moving a layer to a sibling's slot shifts only entries with the same parent. Moving a whole group leaves its children's slots and relative bounds intact. A hidden child still occupies its slot in a packed group.

## Arrangement must preserve an unchanged document exactly

The editor compares the result with the draft to enable commands and record history. Ignore subpixel floating-point drift when recomputing centers and equal gaps. Avoid applying the interactive minimum size to an alignment, since ungrouping can legitimately produce smaller layers. Only freely positioned siblings share a frame suitable for these operations.
