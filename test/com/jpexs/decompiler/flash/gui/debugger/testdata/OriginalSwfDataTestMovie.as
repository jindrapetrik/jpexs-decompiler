package {
    import flash.display.Sprite;
    import flash.events.Event;
    import flash.net.URLLoader;
    import flash.net.URLLoaderDataFormat;
    import flash.net.URLRequest;
    import flash.text.TextField;
    import flash.utils.ByteArray;
    import flash.utils.getQualifiedClassName;

    // Compile with -use-network=false. The Java test's main() writes the
    // instrumented movie and its original.swf reference into the same folder.
    public class OriginalSwfDataTestMovie extends Sprite {
        private var savedInfo:Object;
        private var checks:int;
        private var reference:URLLoader;

        public function OriginalSwfDataTestMovie() {
            reference = new URLLoader();
            reference.dataFormat = URLLoaderDataFormat.BINARY;
            reference.addEventListener(Event.COMPLETE, run);
            reference.load(new URLRequest("original.swf"));
        }

        private function run(event:Event):void {
            try {
                var expected:ByteArray = reference.data;
                // This must work before any access through Stage. Protected
                // movies also read their own bytes directly on the root.
                compare(this.loaderInfo.bytes, expected, "direct document object");
                var document:Object = this;
                compare(document["loaderInfo"]["bytes"], expected, "document alias and brackets");
                var savedDocumentInfo:Object = document["loaderInfo"];
                var s:Object = stage;
                savedInfo = s["loaderInfo"];
                compare(stage.loaderInfo.bytes, expected, "direct stage");
                compare(s["loaderInfo"]["bytes"], expected, "stage alias and brackets");
                compare(savedInfo["bytes"], expected, "field alias");
                compare(readViaArgument(savedInfo), expected, "method argument");
                var key:String = ["by", "tes"].join("");
                compare(savedInfo[key], expected, "runtime name");
                compare(savedDocumentInfo.bytes, expected, "document LoaderInfo retained after Stage access");
                var first:ByteArray = savedInfo.bytes;
                if (getQualifiedClassName(first).indexOf("originaldata") < 0) {
                    throw new Error("Expected OriginalData");
                }
                if (first === savedInfo.bytes) {
                    throw new Error("Shared instance");
                }
                first[0] = 0;
                compare(savedInfo.bytes, expected, "fresh instance after mutation");
                var unrelated:Object = {bytes: 123, other: 456};
                if (unrelated.bytes !== 123 || unrelated[key] !== 123) {
                    throw new Error("Unrelated bytes");
                }
                key = "other";
                if (unrelated[key] !== 456) {
                    throw new Error("Unrelated dynamic property");
                }
                var count:int = 0;
                var objectWithGetter:Object = new OriginalDataGetterCheck(function():void { count++; });
                if (objectWithGetter.bytes !== 789 || count !== 1) {
                    throw new Error("Getter evaluation");
                }
                var nil:Object = null;
                try {
                    var ignored:* = nil.bytes;
                    throw new Error("Missing null error");
                } catch (error:TypeError) {
                    checks++;
                }
                write("PASS " + checks + " checks");
            } catch (error:Error) {
                write("FAIL " + error + "\n" + error.getStackTrace());
            }
        }

        private function readViaArgument(info:Object):ByteArray {
            return info["bytes"];
        }

        private function compare(actual:ByteArray, expected:ByteArray, label:String):void {
            if (actual.length != expected.length) {
                throw new Error(label + " length " + actual.length + " != " + expected.length);
            }
            for (var i:int = 0; i < expected.length; i++) {
                if (actual[i] != expected[i]) {
                    throw new Error(label + " offset " + i);
                }
            }
            checks++;
        }

        private function write(message:String):void {
            var output:TextField = new TextField();
            output.width = 750;
            output.height = 500;
            output.text = message;
            addChild(output);
        }
    }
}

class OriginalDataGetterCheck {
    private var callback:Function;
    public function OriginalDataGetterCheck(callback:Function) { this.callback = callback; }
    public function get bytes():int { callback(); return 789; }
}
