Runtime regression for original SWF bytes
=========================================

Compile `OriginalSwfDataTestMovie.as` with the Flex SDK (`mxmlc`), using
`-use-network=false -target-player=11.2 -swf-version=15 -debug=true`.

After compiling the Java application and tests, run:

```text
java -cp "build/classes;build/test;lib/*;testlib/*" com.jpexs.decompiler.flash.gui.debugger.OriginalSwfDataTest <compiled-movie.swf> <output-directory>
```

Open `instrumented.swf` from that output directory in a standalone Flash Player.
Keep the generated `original.swf` beside it. Expected result: `PASS 10 checks`.

The movie compares every byte with the original decompressed file. It covers
Document object and Stage aliases, stored LoaderInfo, method arguments, constant and computed
property names, separate instances after indexed writes, unrelated properties,
getter evaluation and null receiver errors. It requires no trust-list changes.
