# Decide what stays visible

Take a typical decision and a costly exception. For a run queue, someone needs to spot a failure, distinguish two similar runs and tell whether a retry is already pending.

- Keep identity, decision-critical state and the distinguishing detail aligned across rows. Use consistent units and align comparable numbers.
- Put occasional diagnostics in details. If people open every row to answer the same question, move that answer into the list.
- Try compact rows for comparison and cards where the content itself varies substantially. Remove repeated headings and decorative badges first. Retain text or shapes alongside semantic color.
- Test two names that differ only at the end. Preserve the distinguishing part or expose the full value to both keyboard and pointer users.

At the same viewport and zoom, count how many items can be judged correctly without opening details. Reject a denser version that increases mistakes or hides exceptions.
