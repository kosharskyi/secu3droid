## A readout has three independent sensor bindings

The caption, value and unit resolve their own sensor even when they share a parent. Set all three during creation. The group has no sensor binding to inherit, and editing one child later must leave its siblings alone.

## A condition and a numeric gauge can coexist

An element can use a gauge for its value and a separate source for visibility and color. The indicator and system warning are mutually exclusive alternatives for that second source. Clearing the condition must preserve the numeric gauge.
