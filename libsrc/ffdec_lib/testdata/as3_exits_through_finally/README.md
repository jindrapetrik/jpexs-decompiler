# as3_exits_through_finally

Minimal SWF used by `ActionScript3ExitsThroughFinallyDecompileTest`.

A `return`, `break`, `continue` or `throw` which leaves a `try` runs the
`finally` block first. In each class of `src/tests` the code after such a
`try`, or the exit itself, was lost or printed wrong.

## Rebuild

`asc.jar` is the compiler of the Apache Flex SDK, `playerglobal.abc` holds the
Flash Player classes. In `src`:

```bash
java -jar asc.jar -import playerglobal.abc $(for f in tests/*.as; do echo "-in $f"; done) \
  -swf Main,100,100 Main.as
mv Main.swf ../bin/as3_exits_through_finally.swf
```
