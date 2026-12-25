## USB must wait for successful foreground promotion

The normal connection's background preference and service cannot protect an offline firmware transfer. Acquire the CPU wake lock and register detach handling after promotion, before entering the loader. A promotion failure must leave FLASH untouched. A missing notification grant can hide progress from the drawer and must not interrupt a running transfer.

## The service needs the destination grant after task removal

Pass the selected document URI with a temporary write grant on the explicit service Intent. The picker grant attached to the Activity may end before the USB read finishes. Do not persist a document permission or include firmware bytes in the command.

## A result must outlive the progress notification

Use distinct notification IDs for the foreground progress and background result, also distinct from the connection and charger services. Stopping foreground removes its notification. Dismiss the result when the tools screen resumes. A notification tap only selects a destination, never a transfer.

## Renaming the service must preserve the notification channel

Keep the existing `firmware_flash` channel ID for transfers so Android retains the user's channel settings. The notification action and IDs must also remain stable across app upgrades.

## Notification progress can skip entire EEPROM stages

The collector throttles updates. A classic reply can pass through its final checksum verification between refreshes, so the last displayed batch may have all 4096 bytes while verification is still pending. Only the terminal session result establishes whether a file was saved.

## Both EEPROM directions use the same boot loader counters

An unconfirmed classic count measures received bytes on a read and bytes sent on a write. Both can reach 4096 before the final reply. The notification can skip that reply and must use the terminal memory-specific result, including when only the exit failed.

## Editor reads have no output grant

The service receives only the single-use token for an editor operation. A loaded image and a saved file have distinct terminal results. Validation can still reject a complete USB read without replacing the current document.
