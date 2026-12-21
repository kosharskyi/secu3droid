## Keep a port reserved until opening and closing finish

The watchdog may close an installed port while its open call is blocked. The transport retains its reservation until both operations return, and closes the port again if opening finishes after cancellation. Serialize driver cleanup separately from reservation checks so another open can fail immediately while close is blocked.
