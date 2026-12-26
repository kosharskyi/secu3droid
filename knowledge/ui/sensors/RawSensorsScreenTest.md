## Compare unclipped row positions before scrolling

Compose clips `boundsInRoot` to the scroll viewport. On a 2560×1600 tablet, several rows below the viewport can report the same top even when their order is correct. Use `getUnclippedBoundsInRoot()` to compare all rows at the same scroll offset.
