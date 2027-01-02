/*
 *  Copyright (C) 2010-2026 JPEXS, All rights reserved.
 * 
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3.0 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library.
 */
package com.jpexs.decompiler.flash;

import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.deobfuscation.AVM2DeobfuscatorGroupParts;
import com.jpexs.decompiler.flash.abc.avm2.deobfuscation.AVM2DeobfuscatorJumps;
import com.jpexs.decompiler.flash.abc.avm2.deobfuscation.AVM2DeobfuscatorSimpleOld;
import com.jpexs.decompiler.flash.abc.avm2.parser.AVM2ParseException;
import com.jpexs.decompiler.flash.abc.avm2.parser.pcode.ASM3Parser;
import com.jpexs.decompiler.flash.abc.avm2.parser.pcode.MissingSymbolHandler;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.AbcIndexing;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3Parser;
import com.jpexs.decompiler.flash.abc.types.ABCException;
import com.jpexs.decompiler.flash.abc.types.ClassInfo;
import com.jpexs.decompiler.flash.abc.types.ConvertData;
import com.jpexs.decompiler.flash.abc.types.Float4;
import com.jpexs.decompiler.flash.abc.types.InstanceInfo;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.MethodInfo;
import com.jpexs.decompiler.flash.abc.types.Multiname;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.abc.types.ScriptInfo;
import com.jpexs.decompiler.flash.abc.types.ValueKind;
import com.jpexs.decompiler.flash.abc.types.traits.Traits;
import com.jpexs.decompiler.flash.abc.types.traits.Trait;
import com.jpexs.decompiler.flash.abc.types.traits.TraitMethodGetterSetter;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.construction.NewCatchIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.executing.CallPropVoidIns;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.exporters.modes.ScriptExportMode;
import com.jpexs.decompiler.flash.helpers.CodeFormatting;
import com.jpexs.decompiler.flash.helpers.HighlightedTextWriter;
import com.jpexs.decompiler.flash.helpers.SWFDecompilerAdapter;
import com.jpexs.decompiler.flash.tags.ABCContainerTag;
import com.jpexs.decompiler.graph.CompilationException;
import com.jpexs.helpers.stat.StatisticData;
import com.jpexs.helpers.stat.Statistics;
import java.io.BufferedInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import macromedia.asc.util.Decimal128;
import org.testng.Assert;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 *
 * @author JPEXS
 */
public class ActionScript3DeobfuscatorTest extends ActionScriptTestBase {

    protected SWF swf;

    @BeforeClass
    public void init() throws IOException, InterruptedException {
        //Main.initLogging(false);
        Configuration.autoDeobfuscate.set(true);
        Configuration.simplifyExpressions.set(false);
        Configuration.decimalAddress.set(false);
        Configuration.decompilationTimeoutSingleMethod.set(Integer.MAX_VALUE);
        Configuration.padAs3PCodeInstructionName.set(false);
        Configuration.useOldStyleGetSetLocalsAs3PCode.set(false);
        Configuration.labelOnSeparateLineAs3PCode.set(true);
        Configuration.decompilationTimeoutSingleMethod.set(5);
        swf = new SWF(new BufferedInputStream(new FileInputStream("testdata/as3/as3.swf")), false);
    }

    private void decompilePCode(String pCode, String expected) throws Exception {
        decompilePCode(pCode, expected, true);
    }

    /**
     * Decompiles p-code without deobfuscation, keeping debugline instructions
     * (line based structures like for loops need them).
     */
    private void decompilePCodeWithLines(String pCode, String expected) throws Exception {
        boolean autoDeobfuscate = Configuration.autoDeobfuscate.get();
        Configuration.autoDeobfuscate.set(false);
        try {
            decompilePCode(pCode, expected, false);
        } finally {
            Configuration.autoDeobfuscate.set(autoDeobfuscate);
        }
    }

    private void decompilePCode(String pCode, String expected, boolean deobfuscate) throws Exception {
        pCode = "code\r\n"
                + "getlocal0\r\n"
                + "pushscope\r\n"
                + pCode
                + "returnvoid\r\n";
        final ABC abc = new ABC(new ABCContainerTag() {
            @Override
            public ABC getABC() {
                return null;
            }

            @Override
            public SWF getSwf() {
                return swf;
            }

            @Override
            public int compareTo(ABCContainerTag o) {
                return 0;
            }

            @Override
            public void setABC(ABC abc) {
            }
        });
        MethodBody b = new MethodBody(abc, new Traits(), new byte[0], new ABCException[0]);
        AVM2Code code = ASM3Parser.parse(abc, new StringReader(pCode), null, new MissingSymbolHandler() {
            //no longer ask for adding new constants
            @Override
            public boolean missingString(String value) {
                return true;
            }

            @Override
            public boolean missingInt(long value) {
                return true;
            }

            @Override
            public boolean missingUInt(long value) {
                return true;
            }

            @Override
            public boolean missingDouble(double value) {
                return true;
            }

            @Override
            public boolean missingDecimal(Decimal128 value) {
                return true;
            }

            @Override
            public boolean missingFloat(float value) {
                return true;
            }

            @Override
            public boolean missingFloat4(Float4 value) {
                return true;
            }
        }, b, new MethodInfo());
        b.setCode(code);
        abc.addMethodBody(b);
        abc.addMethodInfo(new MethodInfo(new int[]{0}, 0, 0, 0, new ValueKind[0], new int[0]));

        ClassInfo ci = new ClassInfo();
        InstanceInfo ii = new InstanceInfo();
        ii.name_index = abc.constants.addMultiname(
                Multiname.createQName(
                        false,
                        abc.constants.getStringId("Test", true),
                        abc.constants.getNamespaceId(Namespace.KIND_PACKAGE, "", 0, true)
                ));
        abc.addClass(ci, ii, 0);
        ScriptInfo si = new ScriptInfo(new Traits());
        abc.script_info.add(si);

        if (deobfuscate) {
            code.removeTraps(null, 0, b, abc, 0, -1, true, pCode);
            code.removeLabelsAndDebugLine(b);
        }
        HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
        String actual = b.toSource(new LinkedHashSet<>(), 10, new ArrayList<>(), swf.getAbcIndex(), 0, new HashSet<>(), -1);
        actual = actual.replace("\r\n", "\n");
        assertEquals(actual, expected);
    }

    private String recompilePCode(String str, SWFDecompilerAdapter deobfuscator) throws IOException, AVM2ParseException, InterruptedException {
        str = "code\r\n"
                + "getlocal0\r\n"
                + "pushscope\r\n"
                + str
                + "returnvoid\r\n";
        final ABC abc = new ABC(new ABCContainerTag() {
            @Override
            public ABC getABC() {
                return null;
            }

            @Override
            public SWF getSwf() {
                return swf;
            }

            @Override
            public int compareTo(ABCContainerTag o) {
                return 0;
            }

            @Override
            public void setABC(ABC abc) {
            }
        });
        MethodBody b = new MethodBody(abc, new Traits(), new byte[0], new ABCException[0]);
        AVM2Code code = ASM3Parser.parse(abc, new StringReader(str), null, b, new MethodInfo());
        b.setCode(code);
        abc.addMethodInfo(new MethodInfo(new int[0], 0, 0, 0, new ValueKind[0], new int[0]));
        deobfuscator.avm2CodeRemoveTraps("test", 0, true, 0, abc, null, 0, b);
        HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
        code.toASMSource(abc, abc.constants, new MethodInfo(), new MethodBody(abc, new Traits(), new byte[0], new ABCException[0]), ScriptExportMode.PCODE, writer);
        writer.finishHilights();
        String ret = writer.toString();
        ret = ret.replaceAll("\r\n +", "\r\n");
        String prefix = "\r\ncode\r\n";
        String suffix = "end ; code";
        return ret.substring(ret.lastIndexOf(prefix) + prefix.length(), ret.lastIndexOf(suffix));
    }

    private String recompile(String str) throws AVM2ParseException, IOException, CompilationException, InterruptedException {
        str = "package { public class Test {  public static function trace(s){ } public static function test(){ " + str + " }   }  }";
        return recompileSource(str);
    }

    private String recompileSource(String str) throws AVM2ParseException, IOException, CompilationException, InterruptedException {
        return recompileSource(str, null);
    }

    private String recompileSource(String str, String scriptInitializer) throws AVM2ParseException, IOException, CompilationException, InterruptedException {
        return recompileSource(str, scriptInitializer, null);
    }

    private String recompileSource(String str, String scriptInitializer, Consumer<ABC> edit) throws AVM2ParseException, IOException, CompilationException, InterruptedException {
        final ABC abc = new ABC(new ABCContainerTag() {
            @Override
            public ABC getABC() {
                return null;
            }

            @Override
            public SWF getSwf() {
                return swf;
            }

            @Override
            public int compareTo(ABCContainerTag o) {
                return 0;
            }

            @Override
            public void setABC(ABC abc) {
            }
        });
        AbcIndexing index = swf.getAbcIndex();
        index.addAbc(abc);
        index.rebuildPkgToObjectsNameMap();
        ActionScript3Parser par = new ActionScript3Parser(index);
        HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
        par.addScript(str, "Test.as", 0, 0, swf.getDocumentClass(), abc);
        if (edit != null) {
            edit.accept(abc);
        }

        ConvertData conversion = new ConvertData();
        ScriptInfo script = abc.script_info.get(0);
        if (scriptInitializer != null) {
            MethodBody body = abc.findBody(script.init_index);
            body.max_regs = 2;
            body.setCode(ASM3Parser.parse(abc, new StringReader(scriptInitializer), null, body, abc.method_info.get(script.init_index)));
            conversion.deobfuscationMode = 0;
        }
        script.getPacks(abc, 0, "", new ArrayList<>()).get(0).toSource(swf.getAbcIndex(), writer, script.traits.traits, conversion, ScriptExportMode.AS, false, false, false);
        writer.finishHilights();
        return writer.toString();
    }

    @DataProvider(name = "invalidExceptionHandlers")
    public Object[][] invalidExceptionHandlers() {
        return new Object[][]{{false, false}, {true, false}, {false, true}, {true, true}};
    }

    @Test(dataProvider = "invalidExceptionHandlers")
    public void testInvalidExceptionTargetDoesNotHideMethod(boolean deobfuscate, boolean keepValidCatch) throws Exception {
        boolean oldDeobfuscate = Configuration.autoDeobfuscate.get();
        Configuration.autoDeobfuscate.set(deobfuscate);
        MethodBody[] original = new MethodBody[1];
        byte[][] bytes = new byte[1][];
        int[] target = new int[1];
        try {
            String result = recompileSource("package { public class Test { public static function test():void {"
                    + "try { trace(\"body\"); } catch(e:Error) { trace(\"caught\"); } } } }", null, abc -> {
                for (Trait trait : abc.class_info.get(0).static_traits.traits) {
                    if (!(trait instanceof TraitMethodGetterSetter)) {
                        continue;
                    }
                    MethodBody body = abc.findBody(((TraitMethodGetterSetter) trait).method_info);
                    ABCException invalid = body.exceptions[0].clone();
                    for (AVM2Instruction ins : body.getCode().code) {
                        if (ins.definition instanceof CallPropVoidIns) {
                            invalid.target = (int) ins.getAddress() + 1;
                            break;
                        }
                    }
                    if (keepValidCatch) {
                        body.exceptions = new ABCException[]{invalid, body.exceptions[0]};
                        for (AVM2Instruction ins : body.getCode().code) {
                            if (ins.definition instanceof NewCatchIns) {
                                ins.setOperand(0, 1, body.getCode(), body);
                            }
                        }
                    } else {
                        body.exceptions = new ABCException[]{invalid};
                    }
                    original[0] = body;
                    bytes[0] = body.getCodeBytes().clone();
                    target[0] = invalid.target;
                    break;
                }
            });
            Assert.assertFalse(result.contains("Decompilation error"), result);
            assertTrue(result.contains("Ignored invalid exception handler #0"), result);
            assertTrue(result.contains("trace(\"body\");"), result);
            assertEquals(result.contains("catch(e:Error)"), keepValidCatch, result);
            assertEquals(result.contains("trace(\"caught\");"), keepValidCatch, result);
            assertEquals(original[0].exceptions.length, keepValidCatch ? 2 : 1);
            assertEquals(original[0].exceptions[0].target, target[0]);
            assertEquals(original[0].getCodeBytes(), bytes[0]);
        } finally {
            Configuration.autoDeobfuscate.set(oldDeobfuscate);
        }
    }

    @DataProvider(name = "provideBasicTrueExpressions")
    public Object[][] provideBasicTrueExpressions() {
        return new Object[][]{
            {"1!=5"}, {"5==5"}, {"1<4"}, {"5>4"}, {"5*6==30"}
        };
    }

    @DataProvider(name = "thisBooleanConversions")
    public Object[][] thisBooleanConversions() {
        return new Object[][]{
            {"convert_b\n"}, {"coerce_b\n"},
            {"convert_b\nconvert_b\n"}, {"convert_b\nnot\nnot\n"}
        };
    }

    @Test(dataProvider = "thisBooleanConversions")
    public void testThisBooleanConversionPreservesFrameScriptCall(String conversion) throws Exception {
        // ghost3_die: the call's receiver and arguments remain on the stack
        // while an always-false !Boolean(this) guards an unreachable return.
        decompilePCode("findpropstrict QName(PackageNamespace(\"\"),\"addFrameScript\")\n"
                + "pushbyte 2\ngetlex QName(PackageInternalNs(\"\"),\"frame3\")\n"
                + "pushbyte 3\ngetlex QName(PackageInternalNs(\"\"),\"frame4\")\n"
                + "getlocal0\n" + conversion + "not\niffalse registerFrames\n"
                + "pushbyte 100\nlookupswitch invalidReturn, [invalidReturn, invalidReturn]\n"
                + "invalidReturn: pushfalse\nnot\nreturnvalue\n"
                + "registerFrames: callpropvoid QName(PackageNamespace(\"\"),\"addFrameScript\"), 4\n",
                "         addFrameScript(2,frame3,3,frame4);\n");
    }

    @DataProvider(name = "shortCircuitConstantAssignments")
    public Object[][] shortCircuitConstantAssignments() {
        return new Object[][]{
            {"iffalse", "&&", false}, {"iftrue", "||", false},
            {"iffalse", "&&", true}, {"iftrue", "||", true}
        };
    }

    @Test
    public void testAsTypeAndCoerceDeclareStringLocal() throws Exception {
        String stringType = "QName(PackageNamespace(\"\"),\"String\")\n";
        decompilePCode("pushnull\nastype " + stringType + "setlocal3\n"
                + "getlocal1\npushbyte 60\nmodulo\nconvert_u\nsetlocal2\n"
                + "getlocal2\ncoerce " + stringType + "coerce " + stringType + "setlocal3\n"
                + "getlocal3\ngetproperty QName(PackageNamespace(\"\"),\"length\")\nreturnvalue\n",
                "         var _loc3_:String = null as String;\n"
                + "         var _loc2_:uint = param1 % 60;\n"
                + "         _loc3_ = _loc2_;\n"
                + "         return _loc3_.length;\n", false);
    }

    @Test
    public void testAsTypeLateAfterUndefinedLocal() throws Exception {
        decompilePCode("pushundefined\nsetlocal2\n"
                + "getlocal1\ngetlex QName(PackageNamespace(\"\"),\"String\")\nastypelate\nsetlocal2\n"
                + "getlocal2\ngetproperty QName(PackageNamespace(\"\"),\"length\")\nreturnvalue\n",
                "         var _loc2_:String = undefined;\n"
                + "         _loc2_ = param1 as String;\n"
                + "         return _loc2_.length;\n", false);
    }

    @Test
    public void testAsTypeLateVectorLocal() throws Exception {
        decompilePCode("getlocal1\ngetlex QName(PackageNamespace(\"__AS3__.vec\"),\"Vector\")\n"
                + "getlex QName(PackageNamespace(\"\"),\"String\")\napplytype 1\nastypelate\nsetlocal2\n"
                + "getlocal2\ngetproperty QName(PackageNamespace(\"\"),\"length\")\nreturnvalue\n",
                "         var _loc2_:Vector.<String> = param1 as Vector.<String>;\n"
                + "         return _loc2_.length;\n", false);
    }

    @Test
    public void testConflictingAsTypesKeepUntypedLocal() throws Exception {
        decompilePCode("getlocal1\nastype QName(PackageNamespace(\"\"),\"String\")\nsetlocal2\n"
                + "getlocal1\nastype QName(PackageNamespace(\"\"),\"Array\")\nsetlocal2\n"
                + "getlocal2\ngetproperty QName(PackageNamespace(\"\"),\"length\")\nreturnvalue\n",
                "         var _loc2_:* = param1 as String;\n"
                + "         _loc2_ = param1 as Array;\n"
                + "         return _loc2_.length;\n", false);
    }

    @Test(dataProvider = "shortCircuitConstantAssignments")
    public void testShortCircuitConstantAssignmentWithTemporary(String branch, String operator, boolean simplify) throws Exception {
        boolean originalSimplify = Configuration.simplifyExpressions.get();
        Configuration.simplifyExpressions.set(simplify);
        try {
            decompilePCode("getlocal1\npushbyte 0\nlessthan\ncoerce_a\ndup\n" + branch + " done\n"
                    + "pop\npushbyte 0\ndup\nsetlocal2\nconvert_i\nsetlocal1\n"
                    + "getlocal2\nkill 2\ncoerce_a\ndone: pop\n",
                    "         param1 < 0 " + operator + " (param1 = 0);\n");
        } finally {
            Configuration.simplifyExpressions.set(originalSimplify);
        }
    }

    @Test
    public void testSimplificationKeepsBranchOnLexicalProperty() throws Exception {
        boolean originalSimplify = Configuration.simplifyExpressions.get();
        Configuration.simplifyExpressions.set(true);
        try {
            String property = "QName(PackageNamespace(\"\"),\"enabled\")\n";
            decompilePCode("findproperty " + property + "getproperty " + property
                    + "iffalse done\n" + switchTrace("live") + "done: pushfalse\niftrue dead\nreturnvoid\n"
                    + "dead: " + switchTrace("unreachable"),
                    "         if(enabled)\n         {\n            trace(\"live\");\n         }\n");
        } finally {
            Configuration.simplifyExpressions.set(originalSimplify);
        }
    }

    @Test
    public void testManyConstantRegisterBranches() throws Exception {
        StringBuilder pcode = new StringBuilder("pushfalse\npushtrue\nsetlocal 128\nsetlocal 129\n");
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < 128; i++) {
            pcode.append("getlocal 128\niftrue check").append(i).append('\n')
                    .append(switchTrace("unreachable"))
                    .append("check").append(i).append(": getlocal 129\niftrue dead").append(i).append('\n')
                    .append(switchTrace("kept" + i))
                    .append("jump next").append(i).append('\n')
                    .append("dead").append(i).append(": ").append(switchTrace("unreachable"))
                    .append("next").append(i).append(": nop\n");
            expected.append("         trace(\"kept").append(i).append("\");\n");
        }
        decompilePCode(pcode.toString(), expected.toString());
    }

    @DataProvider(name = "constantSwitchIndices")
    public Object[][] constantSwitchIndices() {
        return new Object[][]{
            {"pushbyte 0", "zero"}, {"pushbyte 1", "one"}, {"pushbyte 2", "two"},
            {"pushbyte -1", "default"}, {"pushbyte 107", "default"},
            {"pushint 2147483647", "default"}, {"pushint -2147483648", "default"},
            {"pushbyte 5\npushbyte 3\nsubtract_i", "two"},
            {"pushdouble 1.8\nconvert_i", "one"},
            {"pushdouble 4294967297\nconvert_i", "one"}
        };
    }

    private String switchTrace(String value) {
        return "findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "pushstring \"" + value + "\"\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n";
    }

    @Test(dataProvider = "constantSwitchIndices")
    public void testConstantLookupSwitch(String index, String selected) throws Exception {
        decompilePCode(index + "\nlookupswitch other, [zero, one, two]\n"
                + "zero: " + switchTrace("zero") + "jump done\n"
                + "one: " + switchTrace("one") + "jump done\n"
                + "two: " + switchTrace("two") + "jump done\n"
                + "other: " + switchTrace("default") + "done:\n",
                "         trace(\"" + selected + "\");\n");
    }

    @Test
    public void testConstantLookupSwitchRemovesObfuscationLoop() throws Exception {
        decompilePCode("jump dispatch\n"
                + "zero: jump dispatch\none: jump dispatch\n"
                + "other: " + switchTrace("selected") + "jump done\n"
                + "dispatch: pushbyte 107\nlookupswitch other, [zero, one]\ndone:\n",
                "         trace(\"selected\");\n");
    }

    @Test
    public void testConstantLookupSwitchPreservesLowerStackAndFallthrough() throws Exception {
        decompilePCode(switchTrace("before")
                + "findpropstrict QName(PackageNamespace(\"\"),\"trace\")\npushstring \"saved\"\n"
                + "pushbyte 0\nlookupswitch other, [zero, one]\n"
                + "zero: callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "one: " + switchTrace("fallthrough") + "jump done\n"
                + "other: pop\npop\n" + switchTrace("unreachable") + "done:\n",
                "         trace(\"before\");\n         trace(\"saved\");\n         trace(\"fallthrough\");\n");
    }

    @DataProvider(name = "switchMergePoints")
    public Object[][] switchMergePoints() {
        return new Object[][]{{""}, {"nop\n"}};
    }

    @Test(dataProvider = "switchMergePoints")
    public void testLookupSwitchWithMergedIndicesIsPreserved(String afterMerge) throws Exception {
        String result = recompilePCode("getlocal0\ngetproperty QName(PackageNamespace(\"\"),\"enabled\")\n"
                + "iftrue alternate\npushbyte 0\njump dispatch\n"
                + "alternate: pushbyte 1\ndispatch: " + afterMerge + "lookupswitch other, [zero, one]\n"
                + "zero: returnvoid\none: returnvoid\nother: returnvoid\n",
                new AVM2DeobfuscatorSimpleOld());
        Assert.assertTrue(result.contains("lookupswitch"), result);
        Assert.assertTrue(result.contains("pushbyte 0") && result.contains("pushbyte 1"), result);
    }

    @Test
    public void testNonIntegerLookupSwitchIndexIsNotCoerced() throws Exception {
        String result = recompilePCode("pushbyte 3\npushbyte 2\ndivide\n"
                + "lookupswitch other, [zero, one]\nzero: returnvoid\none: returnvoid\nother: returnvoid\n",
                new AVM2DeobfuscatorSimpleOld());
        Assert.assertTrue(result.contains("lookupswitch"), result);
    }

    @DataProvider(name = "stackCounterBranches")
    public Object[][] stackCounterBranches() {
        return new Object[][]{{"iffalse", ""}, {"iftrue", "not\n"}};
    }

    @Test(timeOut = 15000)
    public void testLargeArrayWithDuplicatedConstantsKeepsEveryInstruction() throws Exception {
        StringBuilder pcode = new StringBuilder();
        int groups = 750;
        for (int i = 0; i < groups; i++) {
            pcode.append("pushshort ").append(i).append("\ndup\ndup\n");
        }
        pcode.append("newarray ").append(groups * 3).append("\nreturnvalue\n");
        String result = recompilePCode(pcode.toString(), new AVM2DeobfuscatorSimpleOld());
        Assert.assertEquals(result.replace("\r\n", "\n").trim(), "getlocal0\npushscope\n" + pcode.toString().trim());
    }

    @Test(dataProvider = "stackCounterBranches")
    public void testStackCountdownKeepsLoopExit(String branch, String negate) throws Exception {
        String result = recompilePCode("pushshort 664\n"
                + "loop: dup\n" + negate + branch + " done\ndecrement_i\njump loop\n"
                + "done: pop\npushbyte 99\nreturnvalue\n", new AVM2DeobfuscatorSimpleOld());
        assertTrue(result.contains(branch), result);
        assertTrue(result.contains("pushbyte 99"), result);
    }

    @Test(dataProvider = "stackCounterBranches")
    public void testConditionalBranchWithMergedStackOperandsIsPreserved(String branch, String negate) throws Exception {
        String result = recompilePCode("getlocal0\ngetproperty QName(PackageNamespace(\"\"),\"enabled\")\n"
                + "iftrue alternate\npushbyte 0\njump join\nalternate: pushbyte 1\n"
                + "join: nop\n" + negate + branch + " selected\npushbyte -99\nreturnvalue\n"
                + "selected: pushbyte 99\nreturnvalue\n", new AVM2DeobfuscatorSimpleOld());
        assertTrue(result.contains("pushbyte -99") && result.contains("pushbyte 99"), result);
    }

    @Test(dataProvider = "stackCounterBranches")
    public void testConstantBranchAcrossUniqueJumpTargets(String branch, String negate) throws Exception {
        String result = recompilePCode("jump setup\n"
                + "decision: " + negate + branch + " rejected\n"
                + "pushbyte 99\nreturnvalue\n"
                + "setup: pushtrue\ndup\npop\njump relay\n"
                + "rejected: pushbyte -99\nreturnvalue\n"
                + "relay: nop\njump decision\n", new AVM2DeobfuscatorSimpleOld());
        Assert.assertFalse(result.contains(branch) || result.contains("pushbyte -99"), result);
        assertTrue(result.contains("pushbyte 99"), result);
    }

    @Test
    public void testConstantLookupSwitchAcrossUniqueJumpTargets() throws Exception {
        String result = recompilePCode("jump setup\n"
                + "decision: lookupswitch other, [zero, one]\n"
                + "zero: pushbyte -98\nreturnvalue\n"
                + "one: pushbyte 99\nreturnvalue\n"
                + "setup: pushbyte 1\njump relay\n"
                + "other: pushbyte -99\nreturnvalue\n"
                + "relay: nop\njump decision\n", new AVM2DeobfuscatorSimpleOld());
        Assert.assertFalse(result.contains("lookupswitch") || result.contains("pushbyte -98") || result.contains("pushbyte -99"), result);
        assertTrue(result.contains("pushbyte 99"), result);
    }

    @Test
    public void testBranchAcrossJumpsWithMergedStackOperandsIsPreserved() throws Exception {
        String result = recompilePCode("getlocal0\ngetproperty QName(PackageNamespace(\"\"),\"enabled\")\n"
                + "iftrue alternate\npushfalse\njump decision\n"
                + "alternate: pushtrue\njump relay\n"
                + "decision: iftrue selected\npushbyte -99\nreturnvalue\n"
                + "selected: pushbyte 99\nreturnvalue\n"
                + "relay: nop\njump decision\n", new AVM2DeobfuscatorSimpleOld());
        assertTrue(result.contains("iftrue") && result.contains("pushbyte -99") && result.contains("pushbyte 99"), result);
    }

    @Test
    public void testConstantConditionInsideStackCountdownStillFolds() throws Exception {
        String result = recompilePCode("pushbyte 3\nloop: dup\niffalse done\ndecrement_i\n"
                + "pushfalse\niftrue unreachable\njump loop\n"
                + "unreachable: pop\npushbyte -99\nreturnvalue\n"
                + "done: pop\npushbyte 99\nreturnvalue\n", new AVM2DeobfuscatorSimpleOld());
        assertTrue(result.contains("iffalse") && result.contains("pushbyte 99"), result);
        Assert.assertFalse(result.contains("iftrue") || result.contains("pushbyte -99"), result);
    }

    @Test
    public void testConstantBranchesAfterRegisterInlining() throws Exception {
        boolean autoDeobfuscate = Configuration.autoDeobfuscate.get();
        // The helper runs removeTraps explicitly; do not repeat it in toSource.
        Configuration.autoDeobfuscate.set(false);
        try {
            decompilePCode(new String(Files.readAllBytes(Paths.get(
                    "testdata/as3_deobfuscation/constantBranchesAfterRegisterInlining.pcode")), StandardCharsets.UTF_8),
                    "         if(this.state.count >= 1)\n"
                    + "         {\n"
                    + "            ++this.state.count;\n"
                    + "            Service.instance().invoke(\"event\");\n"
                    + "            this.value *= 3;\n"
                    + "            this.enabled = true;\n"
                    + "            if(this.state.phase == 5)\n"
                    + "            {\n"
                    + "               this.state.phase = 6;\n"
                    + "            }\n"
                    + "            Observer.notify();\n"
                    + "         }\n");
        } finally {
            Configuration.autoDeobfuscate.set(autoDeobfuscate);
        }
    }

    @DataProvider(name = "provideBasicFalseExpressions")
    public Object[][] provideBasicFalseExpressions() {
        return new Object[][]{
            {"1==5"}, {"5!=5"}, {"1>4"}, {"5<4"}, {"5*7==12"}
        };
    }

    @Test(dataProvider = "provideBasicTrueExpressions")
    public void testRemoveBasicTrueExpressions(String expression) throws IOException, CompilationException, InterruptedException, TimeoutException, AVM2ParseException {
        String res = recompile("if(" + expression + "){"
                + "trace(\"OK\");"
                + "} else {"
                + "trace(\"FAIL\");"
                + "}");
        if (res.contains("\"FAIL\"")) {
            fail("OnFalse clause was not removed: " + res);
        }
        if (!res.contains("\"OK\"")) {
            fail("OnTrue clause was removed: " + res);
        }
    }

    @Test(dataProvider = "provideBasicFalseExpressions")
    public void testRemoveBasicFalseExpressions(String expression) throws Exception {
        String res = recompile("if(" + expression + "){"
                + "trace(\"FAIL\");"
                + "} else {"
                + "trace(\"OK\");"
                + "}");
        if (res.contains("\"FAIL\"")) {
            fail("OnTrue clause was not removed:" + res);
        }
        if (!res.contains("\"OK\"")) {
            fail("OnFalse clause was removed:" + res);
        }
    }

    @Test
    public void testRemoveKnownVariables() throws Exception {
        String res = recompile("var a = true; var b = false;"
                + "if(a){"
                + "trace(\"OK1\");"
                + "}else{"
                + "trace(\"FAIL1\");"
                + "}"
                + "if(b){"
                + "trace(\"FAIL2\");"
                + "}else{"
                + "trace(\"OK2\");"
                + "}");
        if (!res.contains("\"OK1\"")) {
            fail("if true OnTrue removed");
        }
        if (!res.contains("\"OK2\"")) {
            fail("if false OnFalse removed");
        }
        if (res.contains("\"FAIL1\"")) {
            fail("if true OnFalse not removed:");
        }
        if (res.contains("\"FAIL2\"")) {
            fail("if false OnTrue not removed");
        }
        if (res.contains("var ")) {
            fail("variables for obfuscation not removed");
        }
        if (res.contains("if")) {
            fail("if clauses not removed");
        }
    }

    @Test
    public void testRemoveKnownVariables2() throws Exception {
        String res = recompile("var a = true; var b = false;"
                + "if(a){"
                + "trace(\"OK1\");"
                + "}else{"
                + "trace(\"FAIL1\");"
                + "}"
                //TODO:
                //+ "a = 59;"
                + "if(b){"
                + "trace(\"FAIL2\");"
                + "}else{"
                + "trace(\"OK2\");"
                + "}");
        if (!res.contains("\"OK1\"")) {
            fail("!OK1:" + res);
        }
        if (res.contains("\"FAIL1\"")) {
            fail("FAIL1");
        }
        if (!res.contains("\"OK2\"")) {
            fail("!OK2");
        }
        if (res.contains("\"FAIL2\"")) {
            fail("FAIL2");
        }
    }

    @Test
    public void testJumps() throws Exception {
        String res = recompilePCode("pushbyte 3\r\n"
                + "pushbyte 4\r\n"
                + "ifeq a\r\n" //should change to ifeq c
                + "jump b\r\n" //should not change
                + "a:jump c\r\n"
                + "c:pushbyte 4\r\n"
                + "b:pushbyte 3\r\n", new AVM2DeobfuscatorJumps());
        Assert.assertEquals(res, "getlocal0\r\n"
                + "pushscope\r\n"
                + "pushbyte 3\r\n"
                + "pushbyte 4\r\n"
                + "ifeq ofs000e\r\n"
                + "jump ofs0010\r\n"
                + "ofs000e:\r\n"
                + "pushbyte 4\r\n"
                + "ofs0010:\r\n"
                + "pushbyte 3\r\n"
                + "returnvoid\r\n");
    }

    @Test
    public void testGroupParts() throws Exception {
        String res = recompilePCode(
                "pushbyte 1\r\npop\r\n"
                + "jump A\r\n"
                + "B:pushbyte 3\r\npop\r\n"
                + "jump C\r\n"
                + "A:pushbyte 2\r\npop\r\n"
                + "jump B\r\n"
                + "C:pushbyte 4\r\npop\r\n", new AVM2DeobfuscatorGroupParts());
        Assert.assertEquals(res, "getlocal0\r\n"
                + "pushscope\r\n"
                + "pushbyte 1\r\n"
                + "pop\r\n"
                + "pushbyte 2\r\n"
                + "pop\r\n"
                + "pushbyte 3\r\n"
                + "pop\r\n"
                + "pushbyte 4\r\n"
                + "pop\r\n"
                + "returnvoid\r\n");
    }

    @Test
    public void testGroupParts2() throws Exception {
        String res = recompilePCode(
                "pushbyte 1\r\npop\r\n"
                + "jump A\r\n"
                + "B:pushbyte 3\r\npop\r\n"
                + "jump C\r\n"
                + "A:pushbyte 2\r\npop\r\n"
                + "jump B\r\n"
                + "C:pushbyte 4\r\npop\r\n", new AVM2DeobfuscatorGroupParts());
        Assert.assertEquals(res, "getlocal0\r\n"
                + "pushscope\r\n"
                + "pushbyte 1\r\n"
                + "pop\r\n"
                + "pushbyte 2\r\n"
                + "pop\r\n"
                + "pushbyte 3\r\n"
                + "pop\r\n"
                + "pushbyte 4\r\n"
                + "pop\r\n"
                + "returnvoid\r\n");
    }

    @Test
    public void testIgnoreLabels() throws Exception {
        decompilePCode("getlocal1\n"
                + "            setlocal2\n"
                + "            pushfalse\n"
                + "            setlocal3\n"
                + "            pushbyte 0\n"
                + "            convert_u\n"
                + "            setlocal 4\n"
                + "            jump ofs00a4\n"
                + "   ofs000f:\n"
                + "            label\n"
                + "            jump ofs001d\n"
                + "   ofs0014:\n"
                + "            label\n"
                + "            getlocal2\n"
                + "            pushstring \"C\"\n"
                + "            ifne ofs001d\n"
                + "   ofs001c:\n"
                + "            label\n" //this label critical to be removed
                + "   ofs001d:\n"
                + "            returnvoid\n"
                + "            pushtrue\n"
                + "            iftrue ofs0023\n"
                + "   ofs0023:\n"
                + "            label\n"
                + "            getlocal0\n"
                + "            getlocal1\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump ofs002d\n"
                + "   ofs002d:\n"
                + "            label\n"
                + "            jump ofs000f\n"
                + "            getlocal0\n"
                + "            getproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            getlocal1\n"
                + "            callpropvoid QName(Namespace(\"http://adobe.com/AS3/2006/builtin\"),\"push\"), 1\n"
                + "            jump ofs003d\n"
                + "   ofs003d:\n"
                + "            label\n"
                + "            getlocal 4\n"
                + "            increment\n"
                + "            convert_u\n"
                + "            setlocal 4\n"
                + "            jump ofs0048\n"
                + "   ofs0048:\n"
                + "            label\n"
                + "            jump ofs002d\n"
                + "            label\n"
                + "            getlocal1\n"
                + "            getlocal0\n"
                + "            getproperty QName(PackageNamespace(\"\"),\"xxx\")\n"
                + "            getlocal 4\n"
                + "            getproperty QName(PackageNamespace(\"\"),\"xxx\")\n"
                + "            ifne ofs005c\n"
                + "   ofs005c:\n"
                + "            pushtrue\n"
                + "            setlocal3\n"
                + "            jump ofs0062\n"
                + "   ofs0062:\n"
                + "            label\n"
                + "            jump ofs001c\n"
                + "   ofs0067:\n"
                + "            label\n"
                + "            getlocal2\n"
                + "            pushstring \"B\"\n"
                + "            ifne ofs0014\n"
                + "            pushbyte 0\n"
                + "            convert_u\n"
                + "            setlocal 4\n"
                + "            jump ofs0048\n"
                + "   ofs0078:\n"
                + "            label\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            getlocal1\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump ofs0062\n"
                + "   ofs0083:\n"
                + "            label\n"
                + "            getlocal3\n"
                + "            pushfalse\n"
                + "            ifne ofs0062\n"
                + "            jump ofs0078\n"
                + "            label\n"
                + "            getlocal 4\n"
                + "            increment\n"
                + "            convert_u\n"
                + "            setlocal 4\n"
                + "            jump ofs0099\n"
                + "   ofs0099:\n"
                + "            label\n"
                + "            jump ofs0083\n"
                + "            pushtrue\n"
                + "            setlocal3\n"
                + "            jump ofs00a4\n"
                + "   ofs00a4:\n"
                + "            getlocal2\n"
                + "            pushstring \"A\"\n"
                + "            ifne ofs0067\n"
                + "            pushbyte 0\n"
                + "            convert_u\n"
                + "            setlocal 4\n"
                + "            jump ofs0099\n", "         var _loc2_:* = param1;\n"
                + "         var _loc4_:uint = 0;\n"
                + "         if(_loc2_ == \"A\")\n"
                + "         {\n"
                + "            _loc4_ = 0;\n"
                + "            trace(param1);\n"
                + "         }\n"
                + "         else if(_loc2_ == \"B\")\n"
                + "         {\n"
                + "            _loc4_ = 0;\n"
                + "         }\n"
                + "         else if(_loc2_ == \"C\")\n"
                + "         {\n"
                 + "         }\n");
    }

    @Test
    public void testSequentialStrictComparisonsNotSwitch() throws Exception {
        decompilePCode("getlocal1\n"
                + "            pushstring \"A\"\n"
                + "            ifstrictne checkB\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"first\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   checkB:\n"
                + "            getlocal1\n"
                + "            pushstring \"B\"\n"
                + "            ifstrictne checkC\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"second\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   checkC:\n"
                + "            getlocal1\n"
                + "            pushstring \"C\"\n"
                + "            ifstrictne finish\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"third\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   finish:\n",
                "         if(param1 === \"A\")\n"
                + "         {\n"
                + "            trace(\"first\");\n"
                + "         }\n"
                + "         if(param1 === \"B\")\n"
                + "         {\n"
                + "            trace(\"second\");\n"
                + "         }\n"
                + "         if(param1 === \"C\")\n"
                + "         {\n"
                + "            trace(\"third\");\n"
                + "         }\n");
    }

    @Test
    public void testSwitchWithInterleavedCaseBodies() throws Exception {
        decompilePCode("getlocal1\n"
                + "            pushstring \"A\"\n"
                + "            ifstrictne checkB\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"first\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump finish\n"
                + "   checkB:\n"
                + "            getlocal1\n"
                + "            pushstring \"B\"\n"
                + "            ifstrictne checkC\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"second\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump finish\n"
                + "   checkC:\n"
                + "            getlocal1\n"
                + "            pushstring \"C\"\n"
                + "            ifstrictne finish\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"third\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   finish:\n",
                "         switch(param1)\n"
                + "         {\n"
                + "            case \"A\":\n"
                + "               trace(\"first\");\n"
                + "               break;\n"
                + "            case \"B\":\n"
                + "               trace(\"second\");\n"
                + "               break;\n"
                + "            case \"C\":\n"
                + "               trace(\"third\");\n"
                + "         }\n");
    }

    @DataProvider(name = "switchSharedExits")
    public Object[][] switchSharedExits() {
        return new Object[][]{{false, false}, {true, false}, {false, true}, {true, true}};
    }

    @DataProvider(name = "stateSwitchModes")
    public Object[][] stateSwitchModes() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "stateSwitchModes")
    public void testSwitchFallthroughDoesNotShareConditionalAssignmentWithOtherCases(boolean deobfuscate) throws Exception {
        decompilePCode("jump dispatch\n"
                + "first: getlocal1\niffalse firstChange\nreturnvoid\n"
                + "firstChange: getlocal0\ngetlocal1\niffalse firstFalse\n"
                + "pushbyte 2\njump firstJoin\nfirstFalse: pushbyte 3\n"
                + "firstJoin: initproperty QName(PackageNamespace(\"\"),\"state\")\njump dispatch\n"
                + "second: getlocal1\niffalse secondChange\nreturnvoid\n"
                + "secondChange: getlocal0\ngetlocal1\niffalse secondFalse\n"
                + "pushbyte 4\njump secondJoin\nsecondFalse: pushbyte 5\n"
                + "secondJoin: initproperty QName(PackageNamespace(\"\"),\"state\")\njump dispatch\n"
                + "done: returnvoid\n"
                + "dispatch: getlocal0\ngetproperty QName(PackageNamespace(\"\"),\"state\")\n"
                + "lookupswitch dispatch, [first, firstChange, second, secondChange, done]\n",
                "         while(true)\n"
                + "         {\n"
                + "            switch(this.state)\n"
                + "            {\n"
                + "               case 0:\n"
                + "                  if(param1)\n"
                + "                  {\n"
                + "                     return;\n"
                + "                  }\n"
                + "               case 1:\n"
                + "                  this.state = param1 ? 2 : 3;\n"
                + "                  break;\n"
                + "               case 2:\n"
                + "                  if(param1)\n"
                + "                  {\n"
                + "                     return;\n"
                + "                  }\n"
                + "               case 3:\n"
                + "                  this.state = param1 ? 4 : 5;\n"
                + "                  break;\n"
                + "               case 4:\n"
                + "                  return;\n"
                + "            }\n"
                + "         }\n", deobfuscate);
    }

    @DataProvider(name = "logicalSwitchCases")
    public Object[][] logicalSwitchCases() {
        return new Object[][]{{"&&", true}, {"||", true}, {"&&", false}, {"||", false}};
    }

    @Test(dataProvider = "logicalSwitchCases")
    public void testBooleanSwitchWithLogicalCaseExpressions(String operator, boolean switchedValue) throws Exception {
        String result = recompileSource("package { public class Test {"
                + "public function test(a:int, b:int):String { var result:String; switch(" + switchedValue + ") {"
                + "case a < 0 " + operator + " b < 0: result = \"negative\"; break;"
                + "case a + 1 == b: result = \"next\"; break;"
                + "case a > 0 " + operator + " b == a: result = \"same\"; break;"
                + "case a > 0 " + operator + " b > a: result = \"larger\"; break;"
                + "default: result = \"other\"; } return result; } } }");
        Assert.assertFalse(result.contains("§§"), result);
        Assert.assertEquals(result.split("switch\\(", -1).length - 1, 1, result);
        String compact = result.replaceAll("\\s+", "");
        assertTrue(compact.contains("switch(" + switchedValue + ")"), result);
        assertTrue(compact.contains("casea<0" + operator + "b<0:"), result);
        assertTrue(compact.contains("casea>0" + operator + "b==a:"), result);
        assertTrue(compact.contains("casea>0" + operator + "b>a:"), result);
    }

    @Test(dataProvider = "switchSharedExits")
    public void testSwitchSharedTailBeforeConditionalExit(boolean booleanSwitch, boolean throwExit) throws Exception {
        String result = recompileSource("package { public class Test {"
                + "public function test(which:int, exit:Boolean):void {"
                + "switch(" + (booleanSwitch ? "true" : "which") + ") {"
                + "case " + (booleanSwitch ? "which == 0" : "0") + ": trace(\"zero\"); break;"
                + "case " + (booleanSwitch ? "which == 1" : "1") + ": trace(\"one\"); break;"
                + "default: return; }"
                + "if (exit) { trace(\"exit\"); " + (throwExit ? "throw new Error();" : "return;") + " }"
                + "trace(\"after\"); } } }");
        Assert.assertFalse(result.contains("§§"), result);
        assertTrue(result.replaceAll("\\s+", "").contains("default:return;}if(exit){trace(\"exit\");"), result);
        assertEquals(result.split("trace\\(\"exit\"\\);", -1).length - 1, 1, result);
        assertEquals(result.split("trace\\(\"after\"\\);", -1).length - 1, 1, result);
    }

    @Test
    public void testLookupSwitchSharedTailWithEarlyReturn() throws Exception {
        decompilePCodeWithLines("getlocal1\nlookupswitch invalid, [zero, one]\n"
                + "zero: " + switchTrace("zero") + "jump shared\n"
                + "one: " + switchTrace("one") + "jump shared\n"
                + "invalid: returnvoid\n"
                + "shared: getlocal1\niffalse after\n" + switchTrace("exit") + "returnvoid\n"
                + "after: " + switchTrace("after"),
                "         switch(param1)\n         {\n"
                + "            case 0:\n               trace(\"zero\");\n               break;\n"
                + "            case 1:\n               trace(\"one\");\n               break;\n"
                + "            default:\n               return;\n         }\n"
                + "         if(param1)\n         {\n            trace(\"exit\");\n            return;\n         }\n"
                + "         trace(\"after\");\n");
    }

    @DataProvider(name = "switchFallthroughReturns")
    public Object[][] switchFallthroughReturns() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "switchFallthroughReturns")
    public void testSwitchSharedTailEndingAtEarlyReturnCase(boolean debugLine) throws Exception {
        decompilePCodeWithLines("getlocal1\nlookupswitch other, [zero, one, done]\n"
                + "zero: " + switchTrace("zero") + "jump shared\n"
                + "one: " + switchTrace("one") + "jump shared\n"
                + "other: " + switchTrace("other") + "jump shared\n"
                + "shared: " + switchTrace("shared")
                + "done: label\n" + (debugLine ? "jump exit\nexit: label\ndebugline 42\nnop\n" : "") + "returnvoid\n",
                "         switch(param1)\n         {\n"
                + "            case 0:\n               trace(\"zero\");\n               break;\n"
                + "            case 1:\n               trace(\"one\");\n               break;\n"
                + "            default:\n               trace(\"other\");\n               break;\n"
                + "            case 2:\n               return;\n         }\n"
                + "         trace(\"shared\");\n");
    }

    @Test(dataProvider = "switchFallthroughReturns")
    public void testSwitchFallthroughToLastCaseAtMethodEnd(boolean inIf) throws Exception {
        String indent = inIf ? "            " : "         ";
        decompilePCodeWithLines((inIf ? "getlocal1\niffalse done\n" : "")
                + "getlocal1\nlookupswitch done, [zero, one]\n"
                + "zero: " + switchTrace("zero")
                + "one: " + switchTrace("one")
                + "done: returnvoid\n",
                (inIf ? "         if(param1)\n         {\n" : "")
                + indent + "switch(param1)\n" + indent + "{\n"
                + indent + "   case 0:\n" + indent + "      trace(\"zero\");\n"
                + indent + "   case 1:\n" + indent + "      trace(\"one\");\n"
                + indent + "}\n"
                + (inIf ? "         }\n" : ""));
    }

    @Test(dataProvider = "switchFallthroughReturns")
    public void testSwitchSharedTailTiedWithFallthroughReturn(boolean inTry) throws Exception {
        String pcode = "pushbyte 0\nsetlocal2\nprotected_start: jump dispatch\n"
                + "zero: label\n" + switchTrace("zero") + "jump shared\n"
                + "one: label\n" + switchTrace("one") + "jump shared\n"
                + "two: label\n" + switchTrace("two") + "jump shared\n"
                + "three: label\n" + switchTrace("three")
                + "four: label\n" + switchTrace("four")
                + "other: label\npushbyte 0\nreturnvalue\n"
                + "dispatch: getlocal1\nlookupswitch other, [zero, one, two, three, four]\n"
                + "shared: getlocal2\npushbyte 0\nifnlt done\npushbyte -1\nreturnvalue\n"
                + "done: getlocal2\nreturnvalue\n";
        String expected = "         var _loc2_:int = 0;\n"
                + "         switch(param1)\n         {\n"
                + "            case 0:\n               trace(\"zero\");\n               break;\n"
                + "            case 1:\n               trace(\"one\");\n               break;\n"
                + "            case 2:\n               trace(\"two\");\n               break;\n"
                + "            case 3:\n               trace(\"three\");\n"
                + "            case 4:\n               trace(\"four\");\n"
                + "            default:\n               return 0;\n         }\n"
                + "         if(_loc2_ < 0)\n         {\n            return -1;\n         }\n"
                + "         return _loc2_;\n";
        if (inTry) {
            pcode += "protected_end: getlocal0\npushscope\nnewcatch 0\ndup\nsetlocal3\ndup\npushscope\nswap\nsetslot 1\n"
                    + "pushbyte -2\nreturnvalue\n"
                    + "try from protected_start to protected_end target protected_end type QName(PackageNamespace(\"\"),\"Error\") name QName(PackageNamespace(\"\"),\"e\") end\n";
            expected = "         var _loc2_:int = 0;\n         try\n         {\n"
                    + expected.substring(expected.indexOf('\n') + 1).replaceAll("(?m)^", "   ")
                    + "         }\n         catch(e:Error)\n         {\n            return -2;\n         }\n";
        }
        decompilePCodeWithLines(pcode, expected);
    }

    @Test
    public void testSwitchFallthroughReturnInsideConditionalTry() throws Exception {
        String result = recompileSource("package { public class Test {"
                + "public function test(which:int, split:Boolean):int { var ret:int = 0; try {"
                + "if (split) { trace(\"split\"); } else { switch(which) {"
                + "case 0: trace(\"zero\"); ret = first(); break;"
                + "case 1: trace(\"one\"); ret = second(); break;"
                + "case 2: trace(\"two\"); ret = third(); break;"
                + "case 3: trace(\"three\");"
                + "case 4: trace(\"four\"); default: return 0; }"
                + "if (ret < 0) { return -1; } } return ret;"
                + "} catch(e:Error) { return -2; } } } }");
        Assert.assertFalse(result.contains("§§"), result);
        assertEquals(result.split("ret < 0", -1).length - 1, 1, result);
        assertTrue(result.replaceAll("\\s+", "").contains("case3:trace(\"three\");case4:trace(\"four\");default:return0;"), result);
    }

    @Test
    public void testSwitchFollowedByStrictComparison() throws Exception {
        decompilePCode("getlocal1\n"
                + "            pushstring \"A\"\n"
                + "            ifstrictne checkB\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"first\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump afterSwitch\n"
                + "   checkB:\n"
                + "            getlocal1\n"
                + "            pushstring \"B\"\n"
                + "            ifstrictne afterSwitch\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"second\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   afterSwitch:\n"
                + "            getlocal1\n"
                + "            pushstring \"C\"\n"
                + "            ifstrictne finish\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"after\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   finish:\n",
                "         switch(param1)\n"
                + "         {\n"
                + "            case \"A\":\n"
                + "               trace(\"first\");\n"
                + "               break;\n"
                + "            case \"B\":\n"
                + "               trace(\"second\");\n"
                + "         }\n"
                + "         if(param1 === \"C\")\n"
                + "         {\n"
                + "            trace(\"after\");\n"
                + "         }\n");
    }

    @Test
    public void testLoopBreakUsesMostCommonExit() throws Exception {
        decompilePCode("            pushbyte 0\n"
                + "            setlocal2\n"
                + "            pushbyte 0\n"
                + "            setlocal3\n"
                + "   condition:\n"
                + "            getlocal2\n"
                + "            pushbyte 10\n"
                + "            ifge after\n"
                + "            getlocal1\n"
                + "            pushstring \"A\"\n"
                + "            ifstricteq found\n"
                + "            getlocal1\n"
                + "            pushstring \"B\"\n"
                + "            ifstricteq found\n"
                + "            inclocal_i 2\n"
                + "            jump condition\n"
                + "   found:\n"
                + "            pushbyte 1\n"
                + "            setlocal3\n"
                + "            jump after\n"
                + "   after:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            getlocal3\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n",
                "         var _loc2_:int = 0;\n"
                + "         var _loc3_:int = 0;\n"
                + "         loop0:\n"
                + "         while(_loc2_ < 10)\n"
                + "         {\n"
                + "            switch(param1)\n"
                + "            {\n"
                + "               case \"A\":\n"
                + "               case \"B\":\n"
                + "                  _loc3_ = 1;\n"
                + "                  break loop0;\n"
                + "            }\n"
                + "            _loc2_++;\n"
                + "         }\n"
                + "         trace(_loc3_);\n");
    }

    @Test
    public void testNestedLoopOuterContinueDoesNotBecomeInnerBreak() throws Exception {
        decompilePCode("            pushbyte 0\n"
                + "            setlocal2\n"
                + "   outer_condition:\n"
                + "            getlocal2\n"
                + "            pushbyte 3\n"
                + "            ifge done\n"
                + "            pushbyte 0\n"
                + "            setlocal3\n"
                + "   inner_condition:\n"
                + "            getlocal3\n"
                + "            pushbyte 3\n"
                + "            ifge after_inner\n"
                + "            getlocal1\n"
                + "            iftrue outer_continue\n"
                + "            inclocal_i 3\n"
                + "            jump inner_condition\n"
                + "   after_inner:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"after inner\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   outer_continue:\n"
                + "            inclocal_i 2\n"
                + "            jump outer_condition\n"
                + "   done:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"done\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n",
                "         var _loc2_:int = 0;\n"
                + "         loop0:\n"
                + "         for(; _loc2_ < 3; _loc2_++)\n"
                + "         {\n"
                + "            var _loc3_:int = 0;\n"
                + "            while(_loc3_ < 3)\n"
                + "            {\n"
                + "               if(!param1)\n"
                + "               {\n"
                + "                  _loc3_++;\n"
                + "                  continue;\n"
                + "               }\n"
                + "               continue loop0;\n"
                + "            }\n"
                + "            trace(\"after inner\");\n"
                + "         }\n"
                + "         trace(\"done\");\n");
    }

    @Test
    public void testOuterContinuePrefixIsNotLoopBreak() throws Exception {
        decompilePCode("            pushbyte 0\n"
                + "            setlocal2\n"
                + "   outer_condition:\n"
                + "            getlocal2\n"
                + "            pushbyte 3\n"
                + "            ifge done\n"
                + "            pushbyte 0\n"
                + "            setlocal3\n"
                + "   inner_condition:\n"
                + "            getlocal3\n"
                + "            pushbyte 3\n"
                + "            ifge after_inner\n"
                + "            getlocal1\n"
                + "            iftrue before_outer_continue\n"
                + "            getlocal3\n"
                + "            pushbyte 1\n"
                + "            ifeq before_outer_continue\n"
                + "            inclocal_i 3\n"
                + "            jump inner_condition\n"
                + "   before_outer_continue:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"before outer continue\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump outer_continue\n"
                + "   after_inner:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"after inner\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   outer_continue:\n"
                + "            inclocal_i 2\n"
                + "            jump outer_condition\n"
                + "   done:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"done\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n",
                "         var _loc2_:int = 0;\n"
                + "         loop0:\n"
                + "         for(; _loc2_ < 3; _loc2_++)\n"
                + "         {\n"
                + "            var _loc3_:int = 0;\n"
                + "            while(_loc3_ < 3)\n"
                + "            {\n"
                + "               if(!param1)\n"
                + "               {\n"
                + "                  if(_loc3_ != 1)\n"
                + "                  {\n"
                + "                     _loc3_++;\n"
                + "                     continue;\n"
                + "                  }\n"
                + "               }\n"
                + "               trace(\"before outer continue\");\n"
                + "               continue loop0;\n"
                + "            }\n"
                + "            trace(\"after inner\");\n"
                + "         }\n"
                + "         trace(\"done\");\n");
    }

    @Test
    public void testSwitchInLoopWithForwardedBreakTarget() throws Exception {
        decompilePCodeWithLines("pushfalse\nsetlocal2\njump repeat\n"
                + "loop: label\njump dispatch\n"
                + "caseZero: label\ngetlocal2\niffalse alternate\n"
                + "pushbyte 1\nsetlocal1\npushtrue\nsetlocal2\njump repeat\n"
                + "alternate: getlocal1\npushbyte 0\nequals\niffalse switchEnd\n"
                + "pushbyte 1\nsetlocal1\npushtrue\nsetlocal2\njump repeat\n"
                + "caseOne: label\nfindpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "pushstring \"one\"\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\njump switchEnd\n"
                + "defaultCase: label\njump switchEnd\n"
                + "dispatch: getlocal1\nlookupswitch defaultCase, [caseZero, caseOne]\n"
                + "switchEnd: jump afterLoop\nrepeat: jump loop\n"
                + "afterLoop: findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "pushstring \"after\"\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n",
                "         var _loc2_:Boolean = false;\n"
                + "         loop0:\n"
                + "         while(true)\n"
                + "         {\n"
                + "            switch(param1)\n"
                + "            {\n"
                + "               case 0:\n"
                + "                  if(_loc2_)\n"
                + "                  {\n"
                + "                     param1 = 1;\n"
                + "                     _loc2_ = true;\n"
                + "                  }\n"
                + "                  else\n"
                + "                  {\n"
                + "                     if(param1 != 0)\n"
                + "                     {\n"
                + "                        break loop0;\n"
                + "                     }\n"
                + "                     param1 = 1;\n"
                + "                     _loc2_ = true;\n"
                + "                  }\n"
                + "                  break;\n"
                + "               case 1:\n"
                + "                  trace(\"one\");\n"
                + "                  break loop0;\n"
                + "               default:\n"
                + "                  break loop0;\n"
                + "            }\n"
                + "         }\n"
                + "         trace(\"after\");\n");
    }

    @Test
    public void testNestedCatchReturningThroughFinally() throws Exception {
        String result = recompileSource("package { public class Test {"
                + "public function test(flag:Boolean):void {"
                + "try {"
                + "if (flag) { trace(\"string\"); } else {"
                + "try { trace(\"inner\"); return; }"
                + "catch (e:Error) { trace(\"inner catch\"); }"
                + "}"
                + "trace(\"after inner\");"
                + "} catch (e:Error) { trace(\"outer catch\"); }"
                + "finally { trace(\"finally\"); }"
                + "} } }").replace("\r\n", "\n");
        assertTrue(!result.contains("§§"), result);
        assertEquals(result.split("trace\\(\"finally\"\\);", -1).length - 1, 1, result);
        assertTrue(result.contains("trace(\"inner\");\n                  return;"), result);
        assertTrue(result.contains("catch(e:Error)\n               {\n                  trace(\"inner catch\");\n               }"), result);
        assertTrue(result.contains("finally\n         {\n            trace(\"finally\");\n         }"), result);
        assertTrue(result.indexOf("trace(\"after inner\");") > result.indexOf("trace(\"inner catch\");"), result);
    }

    @DataProvider(name = "catchScopeSetups")
    public Object[][] catchScopeSetups() {
        return new Object[][]{{false, false}, {true, false}, {true, true}};
    }

    @Test(dataProvider = "catchScopeSetups")
    public void testTryRangeOverlapsCatchScopeSetup(boolean coversNewCatch, boolean loopInCatch) throws Exception {
        decompilePCodeWithLines("newactivation\ndup\nsetlocal2\npushscope\n"
                + "protected_start: findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "pushstring \"work\"\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "pushnull\nreturnvalue\n"
                + "security_handler: getlocal0\npushscope\ngetlocal2\npushscope\n"
                + (coversNewCatch ? "" : "protected_end:\n") + "newcatch 0\n"
                + (coversNewCatch ? "protected_end:\n" : "")
                + "dup\nsetlocal3\ndup\npushscope\nswap\nsetslot 1\n"
                + (loopInCatch ? "repeat_security: label\n" : "")
                + "findpropstrict QName(PackageNamespace(\"\"),\"trace\")\npushstring \"security\"\n"
                + "callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + (loopInCatch ? "getlocal1\niftrue repeat_security\n" : "")
                + "popscope\nkill 3\njump done\n"
                + "error_handler: getlocal0\npushscope\ngetlocal2\npushscope\nnewcatch 1\n"
                + "dup\nsetlocal3\ndup\npushscope\nswap\nsetslot 1\n"
                + "findpropstrict QName(PackageNamespace(\"\"),\"trace\")\npushstring \"error\"\n"
                + "callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\npopscope\nkill 3\n"
                + "done: pushnull\nreturnvalue\n"
                + "try from protected_start to protected_end target security_handler type QName(PackageNamespace(\"\"),\"SecurityError\") name QName(PackageNamespace(\"\"),\"e\") end\n"
                + "try from protected_start to protected_end target error_handler type QName(PackageNamespace(\"\"),\"Error\") name QName(PackageNamespace(\"\"),\"e\") end\n",
                "         try\n"
                + "         {\n"
                + "            trace(\"work\");\n"
                + "            return null;\n"
                + "         }\n"
                + "         catch(e:SecurityError)\n"
                + "         {\n"
                + (loopInCatch ? "            do\n            {\n               trace(\"security\");\n            }\n            while(param1);\n"
                        : "            trace(\"security\");\n")
                + "         }\n"
                + "         catch(e:Error)\n"
                + "         {\n"
                + "            trace(\"error\");\n"
                + "         }\n"
                + "         return null;\n");
    }

    @DataProvider(name = "enumerationSharedTails")
    public Object[][] enumerationSharedTails() {
        return new Object[][]{{false, false}, {true, false}, {false, true}, {true, true}};
    }

    @Test(dataProvider = "enumerationSharedTails")
    public void testEnumerationKeepsSharedTailInsideBody(boolean each, boolean skipTail) throws Exception {
        String result = recompileSource("package { public class Test {"
                + "public function test(items:Array):void {"
                + "for " + (each ? "each " : "") + "(var entry:* in items) {"
                + (skipTail ? "if (entry.skip) { continue; }" : "")
                + "if (entry.active) { switch(entry.kind) {"
                + "case 1: trace(\"one\"); break;"
                + "case 2: trace(\"two\"); break; } }"
                + "trace(\"tail\"); } trace(\"after\"); } } }").replace("\r\n", "\n");
        Assert.assertFalse(result.contains("§§"), result);
        String expected = (each ? "foreach" : "for") + "(varentryinitems){"
                + (skipTail ? "if(!entry.skip){" : "")
                + "if(entry.active){switch(entry.kind){case1:trace(\"one\");break;case2:trace(\"two\");}}"
                + "trace(\"tail\");" + (skipTail ? "}" : "") + "}trace(\"after\");";
        assertTrue(result.replaceAll("\\s+", "").contains(expected), result);
    }

    @Test
    public void testCatchReturningThroughUnconditionalFinallyReturn() throws Exception {
        String result = recompileSource("package { public class Test {"
                + "public function test():void {"
                + "try { trace(\"try\"); }"
                + "catch (e:ArgumentError) { trace(e); return; }"
                + "finally { return; }"
                + "} } }").replace("\r\n", "\n");
        assertTrue(!result.contains("§§"), result);
        assertTrue(!result.contains("unpopped"), result);
        assertTrue(!result.matches("(?s).*addr[0-9a-f]+:.*"), result);
        assertTrue(result.contains("trace(\"try\");"), result);
        assertTrue(result.contains("catch(e:ArgumentError)\n         {\n            trace(e);\n         }"), result);
        assertTrue(result.contains("finally\n         {\n            return;\n         }"), result);
    }

    @Test
    public void testSwitchCasesPreserveCatchScope() throws Exception {
        decompilePCodeWithLines(
                "protected_start:\n" + switchTrace("work")
                + "protected_end: jump done\n"
                + "handler: getlocal0\npushscope\nnewcatch 0\ndup\nsetlocal2\ndup\npushscope\nswap\nsetslot 1\n"
                + "jump selector\n"
                + "handled: " + switchTrace("handled") + "popscope\nkill 2\njump done\n"
                + "rethrow: getscopeobject 1\ngetslot 1\nthrow\n"
                + "selector: pushtrue\nsetlocal3\n"
                + "getscopeobject 1\ngetslot 1\ngetlex QName(PackageNamespace(\"\"),\"ArgumentError\")\n"
                + "istypelate\ngetlocal3\nifstrictne next\npushbyte 0\njump dispatch\n"
                + "next: getscopeobject 1\ngetslot 1\ngetlex QName(PackageNamespace(\"\"),\"TypeError\")\n"
                + "istypelate\ngetlocal3\nifstrictne otherwise\npushbyte 1\njump dispatch\n"
                + "otherwise: pushbyte 2\n"
                + "dispatch: kill 3\nlookupswitch rethrow, [handled, handled, rethrow]\n"
                + "done: " + switchTrace("after")
                + "try from protected_start to protected_end target handler type QName(PackageNamespace(\"\"),\"Error\") name QName(PackageNamespace(\"\"),\"e\") end\n",
                "         try\n"
                + "         {\n            trace(\"work\");\n         }\n"
                + "         catch(e:Error)\n"
                + "         {\n            switch(true)\n            {\n"
                + "               case e is ArgumentError:\n"
                + "               case e is TypeError:\n"
                + "                  trace(\"handled\");\n                  break;\n"
                + "               default:\n                  throw e;\n"
                + "            }\n         }\n"
                + "         trace(\"after\");\n");
    }

    @Test
    public void testFinallyWithSplitExceptionHandler() throws Exception {
        decompilePCodeWithLines(
                "   protected_start:\n"
                + "            findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"work\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump normal_exit\n"
                + "            pushtrue\n"
                + "            pop\n"
                + "   normal_exit:\n"
                + "            pushbyte -1\n"
                + "   protected_end:\n"
                + "            jump cleanup\n"
                + "   handler:\n"
                + "            getlocal0\n"
                + "            pushscope\n"
                + "            jump save_exception\n"
                + "            pushtrue\n"
                + "            pop\n"
                + "   save_exception:\n"
                + "            coerce_a\n"
                + "            setlocal2\n"
                + "            pushbyte 0\n"
                + "            jump cleanup\n"
                + "   rethrow:\n"
                + "            getlocal2\n"
                + "            kill 2\n"
                + "            throw\n"
                + "   cleanup:\n"
                + "            findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"cleanup\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            lookupswitch done, [rethrow]\n"
                + "   done:\n"
                + "            findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"after\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            try from protected_start to protected_end target handler type null name null end\n",
                "         try\n"
                + "         {\n"
                + "            trace(\"work\");\n"
                + "         }\n"
                + "         finally\n"
                + "         {\n"
                + "            trace(\"cleanup\");\n"
                + "         }\n"
                + "         trace(\"after\");\n");
    }

    @DataProvider(name = "savedFinallySelectors")
    public Object[][] savedFinallySelectors() {
        return new Object[][]{
            {false, false, true}, {true, false, true}, {false, true, true}, {true, true, true},
            {false, false, false}, {true, false, false}, {false, true, false}, {true, true, false}
        };
    }

    @Test(dataProvider = "savedFinallySelectors")
    public void testNestedTryPreservesOuterFinallySelector(boolean coerce, boolean reuseRegister, boolean conditional) throws Exception {
        String inner = "try\n"
                + "{\n"
                + "   trace(\"inner\");\n"
                + "}\n"
                + "catch(e:Error)\n"
                + "{\n"
                + "}";
        if (conditional) {
            inner = "if(param1)\n{\n" + inner.replaceAll("(?m)^", "   ") + "\n}";
        }
        StringBuilder expected = new StringBuilder("         try\n         {\n            trace(\"work\");\n"
                + "         }\n         catch(e:Error)\n         {\n         }\n         finally\n         {\n");
        expected.append(inner.replaceAll("(?m)^", "            ")).append("\n         }\n         trace(\"after\");\n");
        if (reuseRegister) {
            expected.append("         var _loc3_:int = 42;\n         trace(_loc3_);\n");
        }
        decompilePCodeWithLines(
                "protected_start:\nfindpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "pushstring \"work\"\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "caught_end: jump normal\n"
                + "outer_catch: getlocal0\npushscope\nnewcatch 0\ndup\nsetlocal 4\ndup\npushscope\nswap\n"
                + "setslot 1\npopscope\nkill 4\n"
                + "normal: pushbyte -1\nprotected_end: jump cleanup\n"
                + "handler: getlocal0\npushscope\ncoerce_a\nsetlocal2\npushbyte 0\njump cleanup\n"
                + "rethrow: getlocal2\nkill 2\nthrow\n"
                + "cleanup: " + (conditional ? "getlocal1\niffalse dispatch\n" : "")
                + "inner_start:\n" + (coerce ? "coerce_a\n" : "") + "setlocal3\n"
                + "findpropstrict QName(PackageNamespace(\"\"),\"trace\")\npushstring \"inner\"\n"
                + "callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\ninner_end: jump restore\n"
                + "inner_handler: getlocal0\npushscope\nnewcatch 2\ndup\nsetlocal 4\ndup\npushscope\nswap\n"
                + "setslot 1\npopscope\nkill 4\n"
                + "restore: getlocal3\n" + (coerce ? "convert_i\n" : "") + "kill 3\n"
                + "dispatch: lookupswitch done, [rethrow]\n"
                + "done: findpropstrict QName(PackageNamespace(\"\"),\"trace\")\npushstring \"after\"\n"
                + "callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + (reuseRegister ? "pushbyte 42\nsetlocal3\nfindpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                        + "getlocal3\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n" : "")
                + "try from protected_start to caught_end target outer_catch type QName(PackageNamespace(\"\"),\"Error\") name QName(PackageNamespace(\"\"),\"e\") end\n"
                + "try from protected_start to protected_end target handler type null name null end\n"
                + "try from inner_start to inner_end target inner_handler type QName(PackageNamespace(\"\"),\"Error\") name QName(PackageNamespace(\"\"),\"e\") end\n",
                expected.toString());
    }

    @Test
    public void testWhileTrue() throws Exception {
        decompilePCode(
                "            getlex QName(PackageNamespace(\"\"),\"Math\")\n"
                + "            getlex QName(PackageNamespace(\"\"),\"Math\")\n"
                + "            debugline 8\n"
                + "            callproperty QName(PackageNamespace(\"\"),\"random\"), 0\n"
                + "            pushbyte 6\n"
                + "            multiply\n"
                + "            callproperty QName(PackageNamespace(\"\"),\"floor\"), 1\n"
                + "            convert_i\n"
                + "            setlocal1\n"
                + "            getlocal1\n"
                + "            debugline 10\n"
                + "            pushbyte 4\n"
                + "            ifngt ofs0034\n"
                + "            jump ofs0030\n"
                + "   ofs002d:\n"
                + "            label\n"
                + "            debugline 11\n"
                + "   ofs0030:\n"
                + "            jump ofs002d\n"
                + "   ofs0034:\n"
                + "            ", "         param1 = int(Math.floor(Math.random() * 6));\n"
                + "         if(param1 <= 4)\n"
                + "         {\n"
                + "            return;\n"
                + "         }\n"
                + "         while(true)\n"
                + "         {\n"
                + "         }\n");

    }

    @Test
    public void testSwitchCasesWithOnlyBreak() throws Exception {
        decompilePCode("jump checks\n"
                + "   caseA:\n"
                + "            label\n"
                + "            jump finish\n"
                + "   caseB:\n"
                + "            label\n"
                + "            jump finish\n"
                + "   caseDefault:\n"
                + "            label\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"play\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump finish\n"
                + "   checks:\n"
                + "            getlocal1\n"
                + "            setlocal2\n"
                + "            pushstring \"A\"\n"
                + "            getlocal2\n"
                + "            ifstrictne checkB\n"
                + "            pushbyte 0\n"
                + "            jump doSwitch\n"
                + "   checkB:\n"
                + "            pushstring \"B\"\n"
                + "            getlocal2\n"
                + "            ifstrictne noMatch\n"
                + "            pushbyte 1\n"
                + "            jump doSwitch\n"
                + "   noMatch:\n"
                + "            pushbyte 2\n"
                + "   doSwitch:\n"
                + "            kill 2\n"
                + "            lookupswitch caseDefault, [caseA, caseB, caseDefault]\n"
                + "   finish:\n",
                "         switch(param1)\n"
                + "         {\n"
                + "            default:\n"
                + "               trace(\"play\");\n"
                + "               break;\n"
                + "            case \"A\":\n"
                + "            case \"B\":\n"
                + "         }\n");
    }

    @Test
    public void testBreakAfterInnerLoopBreakBeforeIf() throws Exception {
        //the code after the middle loop is a precontinue of the outer loop,
        //it must stay the break target of the middle loop (no goto)
        decompilePCode("pushbyte 0\n"
                + "            setlocal 4\n"
                + "            jump iCond\n"
                + "   iBody:\n"
                + "            label\n"
                + "            pushbyte 0\n"
                + "            setlocal2\n"
                + "            jump jCond\n"
                + "   jBody:\n"
                + "            label\n"
                + "            getlocal1\n"
                + "            getlocal2\n"
                + "            getproperty MultinameL([PackageNamespace(\"\")])\n"
                + "            pushnull\n"
                + "            ifne jNext\n"
                + "            pushbyte 0\n"
                + "            setlocal3\n"
                + "            jump kCond\n"
                + "   kBody:\n"
                + "            label\n"
                + "            getlocal1\n"
                + "            getlocal3\n"
                + "            getproperty MultinameL([PackageNamespace(\"\")])\n"
                + "            pushnull\n"
                + "            ifeq kNext\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"found\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump afterK\n"
                + "   kNext:\n"
                + "            getlocal3\n"
                + "            increment_i\n"
                + "            setlocal3\n"
                + "   kCond:\n"
                + "            getlocal3\n"
                + "            pushbyte 10\n"
                + "            iflt kBody\n"
                + "   afterK:\n"
                + "            jump afterJ\n"
                + "   jNext:\n"
                + "            getlocal2\n"
                + "            increment_i\n"
                + "            setlocal2\n"
                + "   jCond:\n"
                + "            getlocal2\n"
                + "            pushbyte 10\n"
                + "            iflt jBody\n"
                + "   afterJ:\n"
                + "            getlocal2\n"
                + "            pushbyte 10\n"
                + "            ifnlt notFound\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"then\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            jump iNext\n"
                + "   notFound:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"else\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   iNext:\n"
                + "            getlocal 4\n"
                + "            increment_i\n"
                + "            setlocal 4\n"
                + "   iCond:\n"
                + "            getlocal 4\n"
                + "            pushbyte 10\n"
                + "            iflt iBody\n",
                "         for(var _loc4_:* = 0; _loc4_ < 10; _loc4_++)\n"
                + "         {\n"
                + "            for(var _loc2_:* = 0; _loc2_ < 10; _loc2_++)\n"
                + "            {\n"
                + "               if(param1[_loc2_] == null)\n"
                + "               {\n"
                + "                  for(var _loc3_:* = 0; _loc3_ < 10; _loc3_++)\n"
                + "                  {\n"
                + "                     if(param1[_loc3_] != null)\n"
                + "                     {\n"
                + "                        trace(\"found\");\n"
                + "                        break;\n"
                + "                     }\n"
                + "                  }\n"
                + "                  break;\n"
                + "               }\n"
                + "            }\n"
                + "            if(_loc2_ < 10)\n"
                + "            {\n"
                + "               trace(\"then\");\n"
                + "            }\n"
                + "            else\n"
                + "            {\n"
                + "               trace(\"else\");\n"
                + "            }\n"
                + "         }\n");
    }

    @Test
    public void testLoopExitWithReturnAndOtherExit() throws Exception {
        //the return exit can be printed in place, the other exit is the break
        decompilePCode("getlocal1\n"
                + "            getproperty QName(PackageNamespace(\"\"),\"done\")\n"
                + "            iftrue after\n"
                + "            jump head\n"
                + "   back:\n"
                + "            label\n"
                + "   head:\n"
                + "            getlocal1\n"
                + "            getproperty QName(PackageNamespace(\"\"),\"available\")\n"
                + "            iftrue body\n"
                + "            returnvoid\n"
                + "   body:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"body\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "            getlocal1\n"
                + "            getproperty QName(PackageNamespace(\"\"),\"more\")\n"
                + "            iftrue back\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"S\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   after:\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            pushstring \"after\"\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n",
                "         if(!param1.done)\n"
                + "         {\n"
                + "            do\n"
                + "            {\n"
                + "               if(!param1.available)\n"
                + "               {\n"
                + "                  return;\n"
                + "               }\n"
                + "               trace(\"body\");\n"
                + "            }\n"
                + "            while(param1.more);\n"
                + "            trace(\"S\");\n"
                + "         }\n"
                + "         trace(\"after\");\n");
    }

    @Test
    public void testObfuscatedSwitch() throws Exception {
        decompilePCode("getlocal0\n"
                + "            pushbyte 0\n"
                + "            initproperty QName(PackageNamespace(\"\"),\"testA\")\n"
                + "            jump ofs0012\n"
                + "            call 7\n"
                + "            throw\n"
                + "            callmethod 1413, 7\n"
                + "   ofs0012:\n"
                + "            jump ofs001a\n"
                + "            ifge ofs001a\n"
                + "   ofs001a:\n"
                + "            jump ofs0024\n"
                + "            equals\n"
                + "            pushwith\n"
                + "            newfunction 30\n"
                + "            pop\n"
                + "            setlocal2\n"
                + "   ofs0024:\n"
                + "            jump ofs0132\n"
                + "            pushwith\n"
                + "            setlocal3\n"
                + "   ofs002a:\n"
                + "            label\n"
                + "            pushtrue\n"
                + "            iftrue ofs0036\n"
                + "            returnvoid\n"
                + "            popscope\n"
                + "            callsuper QName(PackageNamespace(\"aaa\"),\"xxx\"), 10\n"
                + "            pushwith\n"
                + "   ofs0036:\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs01ff\n"
                + "            pushwith\n"
                + "            setlocal0\n"
                + "   ofs0040:\n"
                + "            label\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            getlocal0\n"
                + "            pushtrue\n"
                + "            iftrue ofs0052\n"
                + "            returnvoid\n"
                + "            popscope\n"
                + "            pushwith\n"
                + "            newfunction 48\n"
                + "            pop\n"
                + "            divide\n"
                + "   ofs0052:\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs01ff\n"
                + "            ifgt ofs0061\n"
                + "   ofs0061:\n"
                + "            label\n"
                + "            jump ofs006a\n"
                + "            ifstricteq ofs006a\n"
                + "   ofs006a:\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs0078\n"
                + "            popscope\n"
                + "            pushwith\n"
                + "            newfunction 4\n"
                + "            throw\n"
                + "            checkfilter\n"
                + "   ofs0078:\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs01ff\n"
                + "            pushwith\n"
                + "            setlocal0\n"
                + "            getlocal3\n"
                + "   ofs0083:\n"
                + "            label\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            pushfalse\n"
                + "            iffalse ofs0094\n"
                + "            returnvoid\n"
                + "            popscope\n"
                + "            equals\n"
                + "            setlocal1\n"
                + "            newactivation\n"
                + "            increment\n"
                + "            decrement\n"
                + "   ofs0094:\n"
                + "            jump ofs01ff\n"
                + "            pushwith\n"
                + "            setlocal2\n"
                + "   ofs009a:\n"
                + "            label\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            getlocal0\n"
                + "            jump ofs00a9\n"
                + "            modulo\n"
                + "            callsupervoid QName(PackageInternalNs(\"xxxx\"),\"tmp\"), 5\n"
                + "            pushwith\n"
                + "   ofs00a9:\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs00b4\n"
                + "            ifge ofs00b4\n"
                + "   ofs00b4:\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs00c1\n"
                + "            popscope\n"
                + "            callproplex QName(PackageNamespace(\"\"),\"xxx\"), 18\n"
                + "            setlocal2\n"
                + "   ofs00c1:\n"
                + "            jump ofs01ff\n"
                + "            ifstrictne ofs00c9\n"
                + "   ofs00c9:\n"
                + "            label\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs00d8\n"
                + "            nextname\n"
                + "            dxns \"position\"\n"
                + "            pushwith\n"
                + "            setlocal2\n"
                + "            returnvalue\n"
                + "   ofs00d8:\n"
                + "            jump ofs01ff\n"
                + "            pushwith\n"
                + "            setlocal3\n"
                + "            getlocal1\n"
                + "   ofs00df:\n"
                + "            label\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            getlocal0\n"
                + "            jump ofs00ef\n"
                + "            popscope\n"
                + "            pushwith\n"
                + "            newfunction 24\n"
                + "            pop\n"
                + "            setlocal3\n"
                + "   ofs00ef:\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs00fa\n"
                + "            ifne ofs00fa\n"
                + "   ofs00fa:\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            jump ofs0107\n"
                + "            popscope\n"
                + "            callproplex TypeName(QName(PackageNamespace(\"__AS3__.vec\"),\"Vector\")<QName(PackageNamespace(\"xxx\"),\"aaa\")>), 15\n"
                + "            throw\n"
                + "   ofs0107:\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            pushtrue\n"
                + "            iftrue ofs0117\n"
                + "            returnvoid\n"
                + "            checkfilter\n"
                + "            pushwith\n"
                + "            newfunction 51\n"
                + "            throw\n"
                + "            instanceof\n"
                + "   ofs0117:\n"
                + "            getlocal0\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"test\"), 0\n"
                + "            pushfalse\n"
                + "            iffalse ofs0127\n"
                + "            returnvoid\n"
                + "            popscope\n"
                + "            setlocal1\n"
                + "            istypelate\n"
                + "            setlocal1\n"
                + "            setlocal2\n"
                + "            divide\n"
                + "   ofs0127:\n"
                + "            jump ofs01ff\n"
                + "            pushwith\n"
                + "            setlocal2\n"
                + "            getlocal1\n"
                + "            jump ofs0132\n"
                + "   ofs0132:\n"
                + "            getlex QName(PackageNamespace(\"\"),\"Abc\")\n"
                + "            getproperty QName(PackageNamespace(\"\"),\"value\")\n"
                + "            setlocal1\n"
                + "            jump ofs013f\n"
                + "            ifle ofs013f\n"
                + "   ofs013f:\n"
                + "            pushbyte 1\n"
                + "            getlocal1\n"
                + "            ifstricteq ofs014a\n"
                + "            jump ofs015e\n"
                + "   ofs014a:\n"
                + "            pushbyte 0\n"
                + "            jump ofs0156\n"
                + "            pushscope\n"
                + "            setlocal0\n"
                + "            istypelate\n"
                + "            nextvalue\n"
                + "            istypelate\n"
                + "            decrement\n"
                + "   ofs0156:\n"
                + "            jump ofs01e3\n"
                + "            ifgt ofs015e\n"
                + "   ofs015e:\n"
                + "            pushbyte 2\n"
                + "            getlocal1\n"
                + "            ifstricteq ofs0169\n"
                + "            jump ofs0178\n"
                + "   ofs0169:\n"
                + "            pushbyte 1\n"
                + "            jump ofs01e3\n"
                + "            jump ofs0173\n"
                + "   ofs0173:\n"
                + "            dup\n"
                + "            callsuper QName(PackageNamespace(\"xxx\"),\"aaa\"), 27\n"
                + "            pop\n"
                + "   ofs0178:\n"
                + "            pushbyte 3\n"
                + "            getlocal1\n"
                + "            ifstricteq ofs0183\n"
                + "            jump ofs018b\n"
                + "   ofs0183:\n"
                + "            pushbyte 2\n"
                + "            jump ofs01e3\n"
                + "            pushwith\n"
                + "            setlocal0\n"
                + "   ofs018b:\n"
                + "            pushbyte 4\n"
                + "            getlocal1\n"
                + "            ifstrictne ofs01a2\n"
                + "            pushbyte 3\n"
                + "            jump ofs01e3\n"
                + "            jump ofs019c\n"
                + "   ofs019c:\n"
                + "            convert_s\n"
                + "            construct 110\n"
                + "            pushwith\n"
                + "            nextvalue\n"
                + "            setlocal2\n"
                + "   ofs01a2:\n"
                + "            pushbyte 5\n"
                + "            getlocal1\n"
                + "            ifstricteq ofs01ad\n"
                + "            jump ofs01b5\n"
                + "   ofs01ad:\n"
                + "            pushbyte 4\n"
                + "            jump ofs01e3\n"
                + "            pushwith\n"
                + "            setlocal2\n"
                + "   ofs01b5:\n"
                + "            pushbyte 6\n"
                + "            jump ofs01bf\n"
                + "            ifgt ofs01bf\n"
                + "   ofs01bf:\n"
                + "            getlocal1\n"
                + "            ifstrictne ofs01d4\n"
                + "            pushbyte 5\n"
                + "            jump ofs01e3\n"
                + "            jump ofs01ce\n"
                + "   ofs01ce:\n"
                + "            popscope\n"
                + "            pushwith\n"
                + "            newfunction 49\n"
                + "            pop\n"
                + "            checkfilter\n"
                + "   ofs01d4:\n"
                + "            jump ofs01e1\n"
                + "            throw\n"
                + "            setlocal3\n"
                + "            getlocal2\n"
                + "            pushbyte 6\n"
                + "            jump ofs01e1\n"
                + "   ofs01e1:\n"
                + "            pushbyte 6\n"
                + "   ofs01e3:\n"
                + "            kill 1\n"
                + "            lookupswitch ofs00df, [ofs002a, ofs0040, ofs0061, ofs0083, ofs009a, ofs00c9, ofs00df]\n"
                + "   ofs01ff:\n"
                + "            getlocal0\n"
                + "            pushbyte 0\n"
                + "            initproperty QName(PackageNamespace(\"\"),\"testX\")\n"
                + "            jump ofs020e\n"
                + "            popscope\n"
                + "            pushwith\n"
                + "            setlocal1\n"
                + "            bitxor\n"
                + "            convert_d\n"
                + "            setlocal2\n"
                + "   ofs020e:\n"
                + "            pushfalse\n"
                + "            iffalse ofs021a\n"
                + "            returnvoid\n"
                + "            typeof\n"
                + "            checkfilter\n"
                + "            bitand\n"
                + "            in\n"
                + "            convert_s\n"
                + "            nextvalue\n"
                + "   ofs021a:\n"
                + "            jump ofs0222\n"
                + "            ifgt ofs0222\n"
                + "   ofs0222:\n"
                + "            pushtrue\n"
                + "            iftrue ofs022d\n"
                + "            returnvoid\n"
                + "            setlocal2\n"
                + "            callsuper QName(PackageNamespace(\"xxx\"),\"aaa\"), 15\n"
                + "            throw\n"
                + "   ofs022d:", "         this.testA = 0;\n"
                + "         switch(Abc.value)\n"
                + "         {\n"
                + "            case 1:\n"
                + "               this.test();\n"
                + "               break;\n"
                + "            case 2:\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "               break;\n"
                + "            case 3:\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "               break;\n"
                + "            case 4:\n"
                + "               this.test();\n"
                + "               break;\n"
                + "            case 5:\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "               break;\n"
                + "            case 6:\n"
                + "               this.test();\n"
                + "               break;\n"
                + "            default:\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "               this.test();\n"
                + "         }\n"
                + "         this.testX = 0;\n");
    }

    @Test
    public void testForInWithSwitchesBeforeBreak() throws Exception {
        String result = recompileSource("package { public class Test { public function test(items:Object):void {"
                + "for (var key:String in items) {"
                + "if (items[key].first) {"
                + "switch (items[key].kind) { case 'a': trace('firstCase'); break; default: trace('firstDefault'); }"
                + "trace('firstEnd'); break; }"
                + "if (items[key].second) {"
                + "switch (items[key].kind) { case 'b': trace('secondCase'); break; default: trace('secondDefault'); }"
                + "trace('secondEnd'); break; }"
                + "} trace('after'); } } }");
        Assert.assertFalse(result.contains("§§") || result.contains("while(true)"), result);
        assertTrue(result.contains(" in items)"), result);
        for (String message : new String[]{"firstCase", "firstDefault", "firstEnd", "secondCase", "secondDefault", "secondEnd", "after"}) {
            assertEquals(result.split("trace\\(\"" + message + "\"\\);", -1).length - 1, 1, result);
        }
    }

    @DataProvider(name = "largeStringSwitchModes")
    public Object[][] largeStringSwitchModes() {
        return new Object[][]{{false}, {true}};
    }

    @Test
    public void testGroupedSwitchCasesBreakOuterLoopAtSharedReturn() throws Exception {
        decompilePCodeWithLines("pushbyte 0\nsetlocal2\njump dispatch\n"
                + "first: inclocal_i 2\njump done\n"
                + "step: declocal_i 1\njump dispatch\n"
                + "fallback: jump done\n"
                + "dispatch: getlocal1\nlookupswitch fallback, [first, first, step, step]\n"
                + "done: getlocal2\nreturnvalue\n",
                "         var _loc2_:int = 0;\n"
                + "         loop0:\n         while(true)\n         {\n"
                + "            switch(param1)\n            {\n"
                + "               case 0:\n               case 1:\n"
                + "                  _loc2_++;\n                  break loop0;\n"
                + "               case 2:\n               case 3:\n                  break;\n"
                + "               default:\n                  break loop0;\n"
                + "            }\n            param1--;\n         }\n         return _loc2_;\n");
    }

    @Test
    public void testSharedTerminalReturnUsesSinglePassBlock() throws Exception {
        decompilePCodeWithLines("getlocal1\npushbyte 10\nifnle second\n"
                + "getlocal1\npushbyte 1\nsubtract\nconvert_i\nsetlocal1\n"
                + "pushbyte 0\ngetlocal1\nifnle firstFailure\njump success\n"
                + "firstFailure: jump failure\nsecond: getlocal1\npushbyte 20\nifnle third\n"
                + "pushbyte 12\ngetlocal1\nifnle secondFailure\n"
                + "getlocal1\npushbyte 5\nsubtract\nconvert_i\nsetlocal1\njump success\n"
                + "secondFailure: jump failure\nthird: getlocal1\npushbyte 30\nifnle failure\n"
                + "pushbyte 22\ngetlocal1\nifnle failure\n"
                + "getlocal1\npushbyte 15\nsubtract\nconvert_i\nsetlocal1\njump success\n"
                + "failure: pushbyte -1\nreturnvalue\n"
                + "success: pushbyte 4\ngetlocal1\nadd\nreturnvalue\n",
                "         while(true)\n         {\n"
                + "            if(param1 <= 10)\n            {\n"
                + "               param1 -= 1;\n               if(0 <= param1)\n               {\n"
                + "                  break;\n               }\n            }\n"
                + "            else if(param1 <= 20)\n            {\n"
                + "               if(12 <= param1)\n               {\n"
                + "                  param1 -= 5;\n                  break;\n               }\n            }\n"
                + "            else if(param1 <= 30)\n            {\n"
                + "               if(22 <= param1)\n               {\n"
                + "                  param1 -= 15;\n                  break;\n               }\n            }\n"
                + "            return -1;\n         }\n         return 4 + param1;\n");
    }

    @DataProvider(name = "switchFallthroughStates")
    public Object[][] switchFallthroughStates() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "switchFallthroughStates")
    public void testSwitchFallthroughStatesStayInsideLoop(boolean guarded) throws Exception {
        String expected = "         while(true)\n         {\n            switch(param1)\n            {\n"
                + "               case 0:\n                  if(!advance)\n                  {\n"
                + "                     continue;\n                  }\n"
                + "                  trace(\"route\");\n                  param1 = 1;\n               case 1:\n"
                + (guarded
                        ? "                  if(ready)\n                  {\n                     trace(\"first\");\n"
                        + "                     param1 = 2;\n                     break;\n                  }\n"
                        + "                  return 0;\n"
                        : "                  trace(\"first\");\n                  param1 = 2;\n")
                + "               case 2:\n                  break;\n               default:\n                  return -1;\n"
                + "            }\n            trace(\"second\");\n            return 1;\n         }\n";
        decompilePCodeWithLines("jump dispatch\nstep: getlex QName(PackageNamespace(\"\"),\"advance\")\n"
                + "iffalse dispatch\n" + switchTrace("route") + "pushbyte 1\nsetlocal1\n"
                + "first: " + (guarded ? "getlex QName(PackageNamespace(\"\"),\"ready\")\niffalse wait\n" : "")
                + switchTrace("first") + "pushbyte 2\nsetlocal1\n"
                + "second: " + switchTrace("second") + "pushbyte 1\nreturnvalue\n"
                + (guarded ? "wait: pushbyte 0\nreturnvalue\n" : "")
                + "fallback: pushbyte -1\nreturnvalue\n"
                + "dispatch: getlocal1\nlookupswitch fallback, [step, first, second]\n", expected);
    }

    @Test(dataProvider = "largeStringSwitchModes", timeOut = 30000)
    public void testLargeStringSwitchKeepsEveryMappingAndDefaultPosition(boolean deobfuscate) throws Exception {
        assertLargeStringSwitch(deobfuscate, 512);
    }

    @Test(dataProvider = "largeStringSwitchModes", timeOut = 60000)
    public void testThousandsOfStringSwitchCasesKeepEveryMapping(boolean deobfuscate) throws Exception {
        assertLargeStringSwitch(deobfuscate, 7080);
    }

    private void assertLargeStringSwitch(boolean deobfuscate, int caseCount) throws Exception {
        List<String> names = new ArrayList<>();
        StringBuilder pcode = new StringBuilder("getlocal1\nsetlocal2\njump dispatch\n");
        for (int i = 0; i < caseCount; i++) {
            if (i == 17) {
                names.add("alias");
            }
            names.add("asset_" + i);
            pcode.append("body").append(i).append(": pushshort ").append(i).append("\nreturnvalue\n");
        }
        pcode.append("defaultBody: pushbyte -1\nreturnvalue\ndispatch:\n");
        StringBuilder expected = new StringBuilder("         switch(param1)\n         {\n");
        List<String> targets = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            if (i == 128) {
                targets.add("defaultBody");
                expected.append("            default:\n               return -1;\n");
            }
            String name = names.get(i);
            int bodyIndex = name.equals("alias") ? 17 : Integer.parseInt(name.substring(6));
            pcode.append("check").append(i).append(": pushstring \"").append(name)
                    .append("\"\ngetlocal2\nifstrictne check").append(i + 1)
                    .append("\npushshort ").append(i < 128 ? i : i + 1).append("\njump lookup\n");
            targets.add("body" + bodyIndex);
            expected.append("            case \"").append(name).append("\":\n");
            if (!name.equals("alias")) {
                expected.append("               return ").append(bodyIndex).append(";\n");
            }
        }
        pcode.append("check").append(names.size()).append(": pushshort 128\nlookup: kill 2\nlookupswitch defaultBody, [")
                .append(String.join(", ", targets)).append("]\n");
        expected.append("         }\n");
        boolean oldDeobfuscate = Configuration.autoDeobfuscate.get();
        int oldTimeout = Configuration.decompilationTimeoutSingleMethod.get();
        Configuration.autoDeobfuscate.set(false);
        Configuration.decompilationTimeoutSingleMethod.set(60);
        try {
            decompilePCode(pcode.toString(), expected.toString(), deobfuscate);
        } finally {
            Configuration.autoDeobfuscate.set(oldDeobfuscate);
            Configuration.decompilationTimeoutSingleMethod.set(oldTimeout);
        }
    }

    @Test
    public void testStringSwitchCasesContinuingOuterLoop() throws Exception {
        String res = recompileSource("package { public class Test { public function testLoop() {"
                + "var result = 0;"
                + "while (true) {"
                + "switch (this.getValue()) {"
                + "case \"a\":"
                + "result = 1;"
                + "continue;"
                + "case \"b\":"
                + "result = 2;"
                + "continue;"
                + "case \"c\":"
                + "result = 3;"
                + "continue;"
                + "}"
                + "break;"
                + "}"
                + "return result;"
                + "} } }");
        Assert.assertTrue(res.contains("function testLoop()"), res);
        Assert.assertTrue(res.contains("case \"a\":"), res);
        Assert.assertTrue(res.contains("case \"b\":"), res);
        Assert.assertTrue(res.contains("case \"c\":"), res);
        Assert.assertFalse(res.contains("§§goto"), res);
    }

    // TODO: JPEXS @Test
    public void testNotRemoveParams() throws Exception {
        String res = recompile("function tst(p1,p2){"
                + "var a = 2;"
                + "var b = 3 * a;"
                + "if(b>1){"
                + "trace(\"OK1\");"
                + "}else{"
                + "trace(\"FAIL1\");"
                + "}"
                + "var c = p1*5;"
                + "if(c){"
                + "trace(\"OK2\");"
                + "}else{"
                + "trace(\"OK3\");"
                + "}"
                + "}");
        if (!res.contains("\"OK1\"")) {
            fail("basic if true onTrue removed");
        }
        if (res.contains("\"FAIL1\"")) {
            fail("basic if true onFalse not removed");
        }
        if (!res.contains("\"OK2\"")) {
            fail("if parameter onTrue removed");
        }
        if (!res.contains("\"OK3\"")) {
            fail("if parameter onFalse removed");
        }
    }

    //TODO: JPEXS @Test
    public void testEvalExpressionAfterWhile() throws Exception {
        String res = recompile("var a = 5;"
                + "while(true){"
                + "if(a==73){"
                + "a = 15;"
                + "}"
                + "if(a==1){"
                + "trace(\"FAIL1\");"
                + "}"
                + "if(a==5){"
                + "a=50;"
                + "}"
                + "if(a == 201){"
                + "break;"
                + "}"
                + "a++;"
                + "if(a == 53){"
                + "a = a + 20;"
                + "}"
                + "if(a>500){"
                + "trace(\"FAIL2\");"
                + "}"
                + "if(a==16){"
                + "a = 200;"
                + "}"
                + "}"
                + ""
                + "if(a == 201){"
                + "trace(\"OK\");"
                + "}else{"
                + "trace(\"FAIL3\");"
                + "}");
        if (res.contains("\"FAIL1\"")) {
            fail("unreachable if onTrue not removed");
        }
        if (res.contains("\"FAIL2\"")) {
            fail("unreachable if onTrue 2 not removed");
        }
        if (res.contains("\"FAIL3\"")) {
            fail("unreachable if onTrue 3 not removed");
        }
        if (!res.contains("\"OK\"")) {
            fail("reachable if onTrue removed");
        }
    }

    @Test
    public void testForFirstCommandDeclaration() throws Exception {
        //var i:int = param1.length; while (i--) trace(i);
        //the assignment and the condition are on the same line, so it is decompiled as for
        decompilePCodeWithLines("debug 1, \"i\", 1, 10\n"
                + "            debugline 10\n"
                + "            getlocal1\n"
                + "            getproperty QName(PackageNamespace(\"\"),\"length\")\n"
                + "            convert_i\n"
                + "            setlocal2\n"
                + "            jump cond\n"
                + "   body:\n"
                + "            label\n"
                + "            debugline 11\n"
                + "            findproperty QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            getlocal2\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "   cond:\n"
                + "            getlocal2\n"
                + "            dup\n"
                + "            decrement_i\n"
                + "            convert_i\n"
                + "            setlocal2\n"
                + "            convert_b\n"
                + "            iftrue body\n",
                "         for(var i:int = int(param1.length); Boolean(i--); )\n"
                + "         {\n"
                + "            trace(i);\n"
                + "         }\n");
    }

    @Test
    public void testRegExpLiteralIsNotComment() throws Exception {
        //as literals, new RegExp("") would be the comment // and new RegExp("*a")
        //the start of the comment /*; a trailing backslash would escape the closing /
        decompilePCode("findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            findpropstrict QName(PackageNamespace(\"\"),\"RegExp\")\n"
                + "            pushstring \"\"\n"
                + "            constructprop QName(PackageNamespace(\"\"),\"RegExp\"), 1\n"
                + "            findpropstrict QName(PackageNamespace(\"\"),\"RegExp\")\n"
                + "            pushstring \"*a\"\n"
                + "            constructprop QName(PackageNamespace(\"\"),\"RegExp\"), 1\n"
                + "            findpropstrict QName(PackageNamespace(\"\"),\"RegExp\")\n"
                + "            pushstring \"a\\\\\"\n"
                + "            constructprop QName(PackageNamespace(\"\"),\"RegExp\"), 1\n"
                + "            findpropstrict QName(PackageNamespace(\"\"),\"RegExp\")\n"
                + "            pushstring \"a+\"\n"
                + "            constructprop QName(PackageNamespace(\"\"),\"RegExp\"), 1\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 4\n",
                "         trace(new RegExp(\"\"),new RegExp(\"*a\"),new RegExp(\"a\\\\\"),/a+/);\n");
    }

    @Test
    public void testAttributeWithRuntimeName() throws Exception {
        //x..@[name] and x.@[name] lost the @ and became x..[name] and x[name]
        decompilePCode("findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "            getlocal1\n"
                + "            pushstring \"a\"\n"
                + "            getdescendants MultinameLA([PackageNamespace(\"\")])\n"
                + "            getlocal1\n"
                + "            pushstring \"b\"\n"
                + "            getproperty MultinameLA([PackageNamespace(\"\")])\n"
                + "            getlocal1\n"
                + "            pushstring \"c\"\n"
                + "            getproperty MultinameL([PackageNamespace(\"\")])\n"
                + "            callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 3\n",
                "         trace(param1..@[\"a\"],param1.@[\"b\"],param1[\"c\"]);\n");
    }

    @Test
    public void testDescendantsPreservesNameTemporary() throws Exception {
        decompilePCodeWithLines("getlex QName(PackageNamespace(\"\"),\"xml\")\n"
                + "getlocal1\n"
                + "findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "pushstring \"marker\"\n"
                + "callpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "getdescendants MultinameL([PackageNamespace(\"\")])\n"
                + "returnvalue\n",
                "         var _temp_2:* = xml;\n"
                + "         var _temp_1:* = param1;\n"
                + "         trace(\"marker\");\n"
                + "         return _temp_2..[_temp_1];\n");
    }

    @DataProvider(name = "integerIncrementAndDecrement")
    public Object[][] integerIncrementAndDecrement() {
        return new Object[][]{{"increment_i", "+"}, {"decrement_i", "-"}};
    }

    @Test(dataProvider = "integerIncrementAndDecrement")
    public void testChainedIndexedAssignmentWithIntegerUpdate(String instruction, String operator) throws Exception {
        //ASC keeps the indexed receiver and key below the expansion of ++uid or --uid.
        decompilePCodeWithLines("getlex QName(PackageNamespace(\"\"),\"table\")\n"
                + "getlocal1\n"
                + "findpropstrict QName(PackageNamespace(\"\"),\"uid\")\n"
                + "dup\n"
                + "setlocal 2\n"
                + "getproperty QName(PackageNamespace(\"\"),\"uid\")\n"
                + instruction + "\n"
                + "dup\n"
                + "setlocal 3\n"
                + "getlocal 2\n"
                + "getlocal 3\n"
                + "setproperty QName(PackageNamespace(\"\"),\"uid\")\n"
                + "kill 3\n"
                + "kill 2\n"
                + "dup\n"
                + "setlocal 2\n"
                + "setproperty MultinameL([PackageNamespace(\"\")])\n"
                + "getlocal 2\n"
                + "kill 2\n"
                + "convert_i\n"
                + "returnvalue\n",
                "         var _temp_4:* = table;\n"
                + "         var _temp_3:* = param1;\n"
                + "         var _loc3_:int;\n"
                + "         var _temp_2:* = _loc3_ = int(int(uid) " + operator + " 1);\n"
                + "         uid = _loc3_;\n"
                + "         var _loc2_:int = _temp_2;\n"
                + "         _temp_4[_temp_3] = _temp_2;\n"
                + "         return _loc2_;\n");
    }

    @DataProvider(name = "updateOperators")
    public Object[][] updateOperators() {
        return new Object[][]{{"++"}, {"--"}};
    }

    @Test(dataProvider = "updateOperators")
    public void testChainedIndexedAssignmentWithTypedPrefixUpdate(String operator) throws Exception {
        String update = "id = table[key] = " + operator + "uid;";
        String source = recompileSource("package {"
                + "import flash.utils.Dictionary;"
                + "public class Test {"
                + "private static var uid:int;"
                + "private static var table:Dictionary = new Dictionary();"
                + "public static function test(key:Object):int {"
                + "var id:int = int(table[key]);"
                + "if(id == 0) { " + update + " }"
                + "return id;"
                + "}"
                + "}"
                + "}");
        assertTrue(source.contains("var id:int = int(table[key]);"), source);
        assertTrue(source.contains(update), source);
    }

    @DataProvider(name = "postUpdates")
    public Object[][] postUpdates() {
        return new Object[][]{{"increment", "++"}, {"decrement", "--"}};
    }

    @Test(dataProvider = "postUpdates")
    public void testIndexedReadWithNumberPropertyPostUpdate(String instruction, String operator) throws Exception {
        decompilePCodeWithLines("getlex QName(PackageNamespace(\"\"),\"inbuf\")\n"
                + "findpropstrict QName(PackageNamespace(\"\"),\"incnt\")\ndup\nsetlocal2\n"
                + "getproperty QName(PackageNamespace(\"\"),\"incnt\")\nconvert_d\ndup\n"
                + instruction + "\nsetlocal3\ngetlocal2\ngetlocal3\n"
                + "setproperty QName(PackageNamespace(\"\"),\"incnt\")\nkill 3\nkill 2\n"
                + "getproperty MultinameL([PackageNamespace(\"\")])\nreturnvalue\n",
                "         return inbuf[incnt" + operator + "];\n");
    }

    @Test(dataProvider = "updateOperators")
    public void testIndexedPropertyPostUpdateInShortCircuit(String operator) throws Exception {
        String result = recompileSource("package { import flash.utils.ByteArray; public class Test {"
                + "private var inbuf:ByteArray; private var incnt:uint;"
                + "public function test():void { var len:uint = inbuf[incnt" + operator + "];"
                + "len |= inbuf[incnt" + operator + "] << 8;"
                + "if(inbuf[incnt" + operator + "] != (~len & 255) || inbuf[incnt" + operator + "] != (~len >> 8 & 255)) {"
                + "throw new Error(\"mismatch\"); } } } }");
        Assert.assertFalse(result.contains("§§"), result);
        Assert.assertEquals(result.split("inbuf\\[incnt" + (operator.equals("++") ? "\\+\\+" : "--") + "\\]", -1).length - 1, 4, result);
    }

    @DataProvider(name = "numberPrefixConditions")
    public Object[][] numberPrefixConditions() {
        return new Object[][]{
            {"++", "||", "Number"}, {"--", "||", "Number"}, {"++", "&&", "Number"}, {"--", "&&", "Number"},
            {"++", "||", "uint"}, {"--", "||", "uint"}, {"++", "&&", "uint"}, {"--", "&&", "uint"}
        };
    }

    @Test(dataProvider = "numberPrefixConditions")
    public void testNumberPropertyPrefixUpdateInShortCircuit(String update, String logical, String type) throws Exception {
        String condition = "ready() " + logical + " " + update + "deadCount == liveTime";
        String result = recompileSource("package { public class Test {"
                + "private var deadCount:" + type + "; private var liveTime:Number;"
                + "private function ready():Boolean { return false; }"
                + "private function removeMe():void { }"
                + "public function test():void { if(" + condition + ") { removeMe(); } }"
                + "} }");
        assertTrue(result.contains("if(" + condition + ")"), result);
        Assert.assertFalse(result.contains("§§"), result);
    }

    @Test(dataProvider = "updateOperators")
    public void testChainedIndexedAssignmentWithNumberPrefixUpdate(String operator) throws Exception {
        String update = "id = table[key] = " + operator + "uid;";
        String source = recompileSource("package { import flash.utils.Dictionary; public class Test {"
                + "private static var uid:Number; private static var table:Dictionary = new Dictionary();"
                + "public static function test(key:Object):Number { var id:Number = Number(table[key]);"
                + "if(id == 0) { " + update + " } return id; } } }");
        assertTrue(source.contains(update), source);
        Assert.assertFalse(source.contains("§§"), source);
    }

    @Test(dataProvider = "updateOperators")
    public void testUnsignedPrefixUpdateReturnsNumberAtOverflow(String operator) throws Exception {
        String initial = "++".equals(operator) ? "4294967295" : "0";
        String result = recompileSource("package { public class Test {"
                + "private var counter:uint = " + initial + ";"
                + "public function test():Number { return " + operator + "counter; }"
                + "} }");
        assertTrue(result.contains("return " + operator + "counter;"), result);
        Assert.assertFalse(result.contains("§§"), result);
    }

    @Test(dataProvider = "updateOperators")
    public void testIntegerPropertyPostUpdateInShortCircuit(String operator) throws Exception {
        String condition = "counter < 2147483647 && counter" + operator + " == 0";
        String result = recompileSource("package { public class Test {"
                + "private var counter:int;"
                + "public function test():Boolean { return " + condition + "; }"
                + "} }");
        assertTrue(result.contains("return " + condition + ";"), result);
    }

    @Test(dataProvider = "postUpdates")
    public void testUnsignedPostUpdateInShortCircuit(String instruction, String operator) throws Exception {
        String readByte = "getlocal2\n"
                + "dup\n"
                + "convert_u\n"
                + "setlocal3\n"
                + instruction + "\n"
                + "convert_u\n"
                + "setlocal2\n"
                + "getlocal3\n"
                + "li8\n";
        decompilePCodeWithLines("getlocal1\n"
                + "convert_u\n"
                + "setlocal2\n"
                + "pushtrue\n"
                + readByte
                + "pushbyte 47\n"
                + "ifne done\n"
                + "pop\n"
                + readByte
                + "pushbyte 42\n"
                + "equals\n"
                + "not\n"
                + "done:\n"
                + "returnvalue\n",
                "         var _loc2_:uint = param1;\n"
                + "         return li8(_loc2_" + operator + ") != 47 || li8(_loc2_" + operator + ") != 42;\n");
    }

    @Test
    public void testSlotIncrementWithTempRegister() throws Exception {
        //ASC compiles i++ of a script variable (a slot of the global scope)
        //with a temporary register, killed at the end
        decompilePCodeWithLines("getglobalscope\n"
                + "            getslot 1\n"
                + "            increment_i\n"
                + "            setlocal2\n"
                + "            getlocal2\n"
                + "            getglobalscope\n"
                + "            swap\n"
                + "            setslot 1\n"
                + "            kill 2\n"
                + "            getglobalscope\n"
                + "            getslot 1\n"
                + "            decrement_i\n"
                + "            setlocal2\n"
                + "            getlocal2\n"
                + "            getglobalscope\n"
                + "            swap\n"
                + "            setslot 1\n"
                + "            kill 2\n",
                "         global.§§slot[1]++;\n"
                + "         global.§§slot[1]--;\n");
    }

    @Test
    public void testSlotArithmeticResultAcrossAssignment() throws Exception {
        // The duplicated result survives the write to the slot and is then
        // recovered from output for the branch condition. Its temporary
        // assignment must be written to the merged output as well.
        decompilePCodeWithLines("getglobalscope\ngetslot 1\n"
                + "pushbyte 2\nadd\ndup\nsetlocal2\ngetlocal2\n"
                + "getglobalscope\nswap\nsetslot 1\nkill 2\n"
                + "iftrue done\ngetlocal1\nreturnvalue\ndone:\n",
                "         var _loc2_:Number = global.§§slot[1] + 2;\n"
                + "         var _temp_3:* = _loc2_;\n"
                + "         global.§§slot[1] = _loc2_;\n"
                + "         if(!_temp_3)\n"
                + "         {\n"
                + "            return param1;\n"
                + "         }\n");
    }

    @DataProvider(name = "slotUpdates")
    public Object[][] slotUpdates() {
        return new Object[][]{{"increment", "++"}, {"increment_i", "++"},
            {"decrement", "--"}, {"decrement_i", "--"}};
    }

    @Test(dataProvider = "slotUpdates")
    public void testSlotPrefixUpdateWithTempRegisterInCondition(String instruction, String operator) throws Exception {
        decompilePCodeWithLines("getglobalscope\ngetslot 1\n"
                + instruction + "\ndup\nsetlocal2\ngetlocal2\n"
                + "getglobalscope\nswap\nsetslot 1\nkill 2\n"
                + "iftrue done\ngetlocal1\nreturnvalue\ndone:\n",
                "         if(!" + operator + "global.§§slot[1])\n"
                + "         {\n"
                + "            return param1;\n"
                + "         }\n");
    }

    @Test(dataProvider = "slotUpdates")
    public void testSlotPrefixUpdateWithTempRegisterReturned(String instruction, String operator) throws Exception {
        decompilePCodeWithLines("getglobalscope\ngetslot 1\n"
                + instruction + "\ndup\nsetlocal2\ngetlocal2\n"
                + "getglobalscope\nswap\nsetslot 1\nkill 2\nreturnvalue\n",
                "         return " + operator + "global.§§slot[1];\n");
    }

    @Test(dataProvider = "slotUpdates")
    public void testSlotPostfixUpdateWithTempRegisterInCondition(String instruction, String operator) throws Exception {
        decompilePCodeWithLines("getglobalscope\ngetslot 1\ndup\n"
                + instruction + "\nsetlocal2\ngetlocal2\n"
                + "getglobalscope\nswap\nsetslot 1\nkill 2\n"
                + "iftrue done\ngetlocal1\nreturnvalue\ndone:\n",
                "         if(!global.§§slot[1]" + operator + ")\n"
                + "         {\n"
                + "            return param1;\n"
                + "         }\n");
    }

    @Test(dataProvider = "slotUpdates")
    public void testSlotPostfixUpdateWithTempRegisterReturned(String instruction, String operator) throws Exception {
        decompilePCodeWithLines("getglobalscope\ngetslot 1\ndup\n"
                + instruction + "\nsetlocal2\ngetlocal2\n"
                + "getglobalscope\nswap\nsetslot 1\nkill 2\nreturnvalue\n",
                "         return global.§§slot[1]" + operator + ";\n");
    }

    @Test
    public void testSlotPostfixUpdateToDifferentSlotKeepsAssignment() throws Exception {
        decompilePCodeWithLines("getglobalscope\ngetslot 1\ndup\n"
                + "increment_i\nsetlocal2\ngetlocal2\n"
                + "getglobalscope\nswap\nsetslot 2\nkill 2\nreturnvalue\n",
                "         var _temp_1:* = global.§§slot[1];\n"
                + "         global.§§slot[2] = int(int(_temp_1) + 1);\n"
                + "         return _temp_1;\n");
    }

    @Test
    public void testSlotUpdateToDifferentSlotKeepsAssignment() throws Exception {
        decompilePCodeWithLines("getglobalscope\ngetslot 1\n"
                + "decrement_i\ndup\nsetlocal2\ngetlocal2\n"
                + "getglobalscope\nswap\nsetslot 2\nkill 2\nreturnvalue\n",
                "         var _loc2_:int = int(int(global.§§slot[1]) - 1);\n"
                + "         var _temp_3:* = _loc2_;\n"
                + "         global.§§slot[2] = _loc2_;\n"
                + "         return _temp_3;\n");
    }

    @DataProvider(name = "nestedEnumerationReads")
    public Object[][] nestedEnumerationReads() {
        return new Object[][]{{"nextvalue", "for each"}, {"nextname", "for"}};
    }

    @Test(dataProvider = "nestedEnumerationReads")
    public void testEnumerationReadInsideChainedAssignment(String instruction, String loop) throws Exception {
        decompilePCodeWithLines("getlocal1\nsetlocal2\npushbyte 0\nsetlocal3\njump check\n"
                + "body:\nlabel\ngetlocal2\ngetlocal3\n" + instruction + "\n"
                + "getproperty QName(PackageNamespace(\"\"),\"value\")\n"
                + "coerce_s\ndup\nsetlocal 4\ngetproperty QName(PackageNamespace(\"\"),\"length\")\n"
                + "convert_u\nsetlocal 5\n"
                + "findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "getlocal 4\ngetlocal 5\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 2\n"
                + "check:\nhasnext2 2, 3\niftrue body\n",
                "         var _loc2_:* = param1;\n"
                + "         var _loc3_:* = 0;\n"
                + "         " + loop + "(_loc3_ in _loc2_)\n"
                + "         {\n"
                + "            var _loc4_:String = (_loc3_).value;\n"
                + "            var _loc5_:uint = uint(_loc4_.length);\n"
                + "            trace(_loc4_,_loc5_);\n"
                + "         }\n");
    }

    @Test
    public void testEnumerationWithoutReadKeepsFirstAssignment() throws Exception {
        decompilePCodeWithLines("getlocal1\nsetlocal2\npushbyte 0\nsetlocal3\njump check\n"
                + "body:\nlabel\npushbyte 7\nsetlocal 4\n"
                + "findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "getlocal 4\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n"
                + "check:\nhasnext2 2, 3\niftrue body\n",
                "         var _loc2_:* = param1;\n"
                + "         var _loc3_:int = 0;\n"
                + "         while(§§hasnext(_loc2_,_loc3_))\n"
                + "         {\n"
                + "            var _loc4_:int = 7;\n"
                + "            trace(_loc4_);\n"
                + "         }\n");
    }

    @DataProvider(name = "enumerationCleanupModes")
    public Object[][] enumerationCleanupModes() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "enumerationCleanupModes")
    public void testEnumerationBreakJoinsAtCleanupBeforeOuterConditionalTail(boolean deobfuscate) throws Exception {
        String pcode = "pushbyte 0\nsetlocal2\npushnull\ncoerce QName(PackageNamespace(\"\"),\"Object\")\nsetlocal3\n"
                + "pushfalse\nsetlocal 4\njump outerTest\n"
                + "outerBody: pushtrue\nsetlocal 4\npushbyte 0\nsetlocal 5\ngetlocal1\ncoerce_a\nsetlocal 6\njump enumTest\n"
                + "enumBody: getlocal 6\ngetlocal 5\nnextvalue\ncoerce QName(PackageNamespace(\"\"),\"Object\")\nsetlocal3\n"
                + "getlocal3\ngetproperty QName(PackageNamespace(\"\"),\"id\")\ngetlocal2\nifne enumTest\n"
                + "pushfalse\nsetlocal 4\njump cleanup\n"
                + "enumTest: hasnext2 6, 5\niftrue enumBody\nnop\n"
                + "cleanup: kill 6\nkill 5\njump missing\n"
                + "increment: inclocal_i 2\njump outerTest\n"
                + "missing: getlocal 4\niffalse increment\nfindpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
                + "getlocal2\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\njump increment\n"
                + "outerTest: getlocal2\npushbyte 4\niflt outerBody\n";
        decompilePCode(pcode, "         var _loc2_:int = 0;\n"
                + "         var _loc3_:Object = null;\n"
                + "         var _loc4_:Boolean = false;\n"
                + "         while(_loc2_ < 4)\n"
                + "         {\n"
                + "            _loc4_ = true;\n"
                + "            for each(_loc3_ in param1)\n"
                + "            {\n"
                + "               if(_loc3_.id == _loc2_)\n"
                + "               {\n"
                + "                  _loc4_ = false;\n"
                + "                  break;\n"
                + "               }\n"
                + "            }\n"
                + "            if(_loc4_)\n"
                + "            {\n"
                + "               trace(_loc2_);\n"
                + "            }\n"
                + "            _loc2_++;\n"
                + "         }\n", deobfuscate);
    }

    @DataProvider(name = "withLoopScopeDepths")
    public Object[][] withLoopScopeDepths() {
        return new Object[][]{{1, false}, {1, true}, {2, false}, {2, true}};
    }

    @Test(dataProvider = "withLoopScopeDepths")
    public void testWithLoopTailKeepsActivationScope(int depth, boolean deobfuscate) throws Exception {
        boolean oldDeobfuscate = Configuration.autoDeobfuscate.get();
        Configuration.autoDeobfuscate.set(deobfuscate);
        try {
            String withStart = depth == 2 ? "with(items[i]) { with(child) {" : "with(items[i]) {";
            String withEnd = depth == 2 ? "} }" : "}";
            String result = recompileSource("package { public class Test {"
                    + "public static function test(items:Array):int {"
                    + "var i:int = 0; var keep:Function = function():int { return i; };"
                    + "while(i < items.length) {" + withStart
                    + "var j:int = 0; while(j < 3) {"
                    + "if(flag) { trace(\"first\"); if(leave) { return keep(); } } else { trace(\"second\"); }"
                    + "j++; } if(tail) { trace(\"tail\"); }"
                    + withEnd + "i++; } return keep(); } } }");
            Assert.assertFalse(result.contains("§§"), result);
            assertTrue(result.contains("with(items[i])"), result);
            assertTrue(result.contains("while(i < items.length)"), result);
            assertEquals(result.split("trace\\(\"first\"\\)", -1).length - 1, 1, result);
            assertEquals(result.split("trace\\(\"second\"\\)", -1).length - 1, 1, result);
            assertEquals(result.split("i\\+\\+", -1).length - 1, 1, result);
        } finally {
            Configuration.autoDeobfuscate.set(oldDeobfuscate);
        }
    }

    @DataProvider(name = "nestedFunctionDepths")
    public Object[][] nestedFunctionDepths() {
        return new Object[][]{{2, false}, {2, true}, {6, false}, {6, true}};
    }

    @Test(dataProvider = "nestedFunctionDepths")
    public void testNestedFunctionPreparationDoesNotMultiplyConversions(int depth, boolean deobfuscate) throws Exception {
        boolean oldStats = Configuration.showStat;
        boolean oldDeobfuscate = Configuration.autoDeobfuscate.get();
        Configuration.showStat = true;
        Configuration.autoDeobfuscate.set(deobfuscate);
        try {
            String nested = "{value:17}";
            for (int i = 0; i < depth; i++) {
                nested = "{factory:function():Object { return " + nested + "; }}";
            }
            HashMap<String, StatisticData> before = new HashMap<>();
            Statistics.addToMap(before);
            String result = recompileSource("package { public class Test { public static function test():Object { return " + nested + "; } } }");
            HashMap<String, StatisticData> after = new HashMap<>();
            Statistics.addToMap(after);
            int conversions = after.get("MethodBody.convert").count
                    - (before.containsKey("MethodBody.convert") ? before.get("MethodBody.convert").count : 0);
            assertTrue(conversions <= (depth + 2) * (depth + 2), "Too many method conversions: " + conversions);
            assertEquals(result.split("function\\(\\):Object", -1).length - 1, depth, result);
            assertTrue(result.contains("\"value\":17"), result);
            Assert.assertFalse(result.contains("§§"), result);
        } finally {
            Configuration.showStat = oldStats;
            Configuration.autoDeobfuscate.set(oldDeobfuscate);
        }
    }

    @Test
    public void testAnonymousFunctionPreparationKeepsLoopLabelsAndRecursion() throws Exception {
        String result = recompileSource("package { public class Test { public static function test(check:Function):Function {"
                + "var recurse:Function = function(n:int):int { return n <= 0 ? 0 : recurse(n - 1); };"
                + "return function():int { outer:while(check()) { while(check()) { if(check()) { break outer; } } }"
                + "return recurse(3); }; } } }");
        assertTrue(result.contains("break loop"), result);
        assertTrue(result.contains("return recurse(3);"), result);
        assertTrue(result.contains("recurse(n - 1)"), result);
        Assert.assertFalse(result.contains("§§"), result);
    }

    @Test
    public void testWildcardVectorElementProperty() throws Exception {
        String result = recompileSource("package { public class Test {"
                + "public static function test(items:Vector.<*>, index:int, key:String):* {"
                + "return items[index][key]; } } }");
        Assert.assertFalse(result.contains("Decompilation error"), result);
        Assert.assertFalse(result.contains("\u00a7\u00a7"), result);
        assertTrue(result.contains("items:Vector.<*>"), result);
        assertTrue(result.contains("return items[index][key];"), result);
    }

    @Test
    public void testScriptInitializerImports() throws Exception {
        //top-level code after the package block, with no other trait outside
        //the package, lost the import of a name from another package
        String res = recompileSource("package { public class Test { } }\n"
                + "import flash.utils.getTimer;\n"
                + "getTimer();");
        res = res.replace("\r\n", "\n");
        int packageEnd = res.lastIndexOf("\n}\n");
        assertTrue(packageEnd != -1, res);
        String afterPackage = res.substring(packageEnd);
        assertTrue(afterPackage.contains("import flash.utils.getTimer;"), res);
        assertTrue(afterPackage.indexOf("import flash.utils.getTimer;") < afterPackage.indexOf("getTimer();"), res);
    }

    @Test
    public void testScriptInitializerImportsNamesEndingInHashDigits() throws Exception {
        String res = recompileSource("package { public class Test { } }",
                "code\n"
                + "getlocal0\n"
                + "pushscope\n"
                + "pushnull\n"
                + "coerce QName(PackageNamespace(\"haxe.io\"),\"#3\")\n"
                + "pop\n"
                + "pushnull\n"
                + "coerce QName(PackageNamespace(\"haxe.io\"),\"Bytes#4\")\n"
                + "pop\n"
                + "returnvoid\n");
        assertTrue(res.contains("import haxe.io.\u00a7#3\u00a7;"), res);
        assertTrue(res.contains("import haxe.io.\u00a7Bytes#4\u00a7;"), res);
        assertTrue(!res.contains("import haxe.io.;"), res);
    }

    @Test
    public void testStaticFieldInitializerUsingScriptLocal() throws Exception {
        String res = recompileSource("package { public class Test { public static var data:Array; public static var literal:int; } }",
                "code\n"
                + "getlocal0\n"
                + "pushscope\n"
                + "getlex QName(PackageNamespace(\"\"),\"Test\")\n"
                + "pushbyte 42\n"
                + "initproperty QName(PackageNamespace(\"\"),\"literal\")\n"
                + "pushbyte 7\n"
                + "newarray 1\n"
                + "setlocal1\n"
                + "getlex QName(PackageNamespace(\"\"),\"Test\")\n"
                + "getlocal1\n"
                + "initproperty QName(PackageNamespace(\"\"),\"data\")\n"
                + "returnvoid\n").replace("\r\n", "\n");
        int packageEnd = res.lastIndexOf("\n}\n");
        assertTrue(packageEnd >= 0, res);
        String classSource = res.substring(0, packageEnd);
        String scriptSource = res.substring(packageEnd);
        assertTrue(classSource.contains("public static var data:Array;"), res);
        assertTrue(classSource.contains("public static var literal:int = 42;"), res);
        assertTrue(scriptSource.contains("var _loc1_:Array = [7];\nTest.data = _loc1_;"), res);
    }

    @DataProvider
    public Object[][] newlyBoundClassInitializers() {
        return new Object[][]{{"", true}, {" = [1]", false}};
    }

    @Test(dataProvider = "newlyBoundClassInitializers")
    public void testStaticFieldWriteOnNewlyBoundClass(String classInitializer, boolean promote) throws Exception {
        String result = recompileSource("package { public class Test { public static var data:Array"
                + classInitializer + "; } }",
                "code\n"
                + "getlocal0\npushscope\ngetglobalscope\n"
                + "getlex QName(PackageNamespace(\"\"),\"Object\")\npushscope\n"
                + "getlex QName(PackageNamespace(\"\"),\"Object\")\nnewclass 0\npopscope\n"
                + "dup\nsetlocal1\ninitproperty QName(PackageNamespace(\"\"),\"Test\")\n"
                + "getlocal1\nnewarray 0\nsetproperty QName(PackageNamespace(\"\"),\"data\")\nreturnvoid\n");
        Assert.assertFalse(result.contains("§§newclass"), result);
        if (promote) {
            assertTrue(result.contains("public static var data:Array = [];"), result);
            Assert.assertFalse(result.contains("Test.data ="), result);
        } else {
            assertTrue(result.contains("public static var data:Array = [1];"), result);
            assertTrue(result.contains("Test.data = [];"), result);
        }
    }

    @DataProvider
    public Object[][] scriptLocalClassInitializers() {
        return new Object[][]{{true, "", true}, {false, "", true}, {true, " = new Test(0)", false}};
    }

    @Test(dataProvider = "scriptLocalClassInitializers")
    public void testStaticFieldWritesThroughClassRegister(boolean slots, String classInitializer, boolean promote) throws Exception {
        String result = recompileSource("package { public class Test {"
                + " public static var second:Test; public static var first:Test" + classInitializer + ";"
                + " public static var names:Array; public var index:int;"
                + " public function Test(value:int) { index = value; } } }",
                "code\ngetlocal0\npushscope\ngetglobalscope\n"
                + "getlex QName(PackageNamespace(\"\"),\"Object\")\npushscope\n"
                + "getlex QName(PackageNamespace(\"\"),\"Object\")\nnewclass 0\npopscope\n"
                + "dup\nsetlocal1\ninitproperty QName(PackageNamespace(\"\"),\"Test\")\n"
                + "getlocal1\nfindpropstrict QName(PackageNamespace(\"\"),\"Test\")\npushbyte 1\n"
                + "constructprop QName(PackageNamespace(\"\"),\"Test\"), 1\n"
                + (slots ? "setslot 2\n" : "setproperty QName(PackageNamespace(\"\"),\"first\")\n")
                + "getlocal1\nfindpropstrict QName(PackageNamespace(\"\"),\"Test\")\npushbyte 2\n"
                + "constructprop QName(PackageNamespace(\"\"),\"Test\"), 1\n"
                + (slots ? "setslot 1\n" : "initproperty QName(PackageNamespace(\"\"),\"second\")\n")
                + "getlocal1\npushstring \"first\"\npushstring \"second\"\nnewarray 2\n"
                + "setproperty QName(PackageNamespace(\"\"),\"names\")\nreturnvoid\n");
        Assert.assertFalse(result.contains("§§"), result);
        Assert.assertFalse(result.contains("_loc1_"), result);
        if (promote) {
            String first = "public static var first:Test = new Test(1);";
            String second = "public static var second:Test = new Test(2);";
            assertTrue(result.contains(first), result);
            assertTrue(result.contains(second), result);
            assertTrue(result.contains("public static var names:Array = [\"first\",\"second\"];"), result);
            assertTrue(result.indexOf(first) < result.indexOf(second), result);
            Assert.assertFalse(result.contains("Test.first ="), result);
        } else {
            assertTrue(result.contains("public static var first:Test = new Test(0);"), result);
            assertTrue(result.contains("Test.first = new Test(1);"), result);
            assertTrue(result.contains("Test.second = new Test(2);"), result);
            assertTrue(result.contains("Test.names = [\"first\",\"second\"];"), result);
        }
    }

    @DataProvider
    public Object[][] scriptClassInitializerBarriers() {
        return new Object[][]{{"findpropstrict QName(PackageNamespace(\"\"),\"trace\")\n"
            + "pushstring \"before\"\ncallpropvoid QName(PackageNamespace(\"\"),\"trace\"), 1\n", "pushbyte 1\n"},
            {"pushbyte 1\nsetlocal2\n", "getlocal2\n"}};
    }

    @Test(dataProvider = "scriptClassInitializerBarriers")
    public void testStaticFieldWritesPreserveScriptOrder(String before, String argument) throws Exception {
        String result = recompileSource("package { public class Test {"
                + " public static var first:Test; public static var second:Test;"
                + " public function Test(value:int) { trace(\"before\"); } } }",
                "code\ngetlocal0\npushscope\ngetglobalscope\n"
                + "getlex QName(PackageNamespace(\"\"),\"Object\")\npushscope\n"
                + "getlex QName(PackageNamespace(\"\"),\"Object\")\nnewclass 0\npopscope\n"
                + "dup\nsetlocal1\ninitproperty QName(PackageNamespace(\"\"),\"Test\")\n"
                + before
                + "getlocal1\nfindpropstrict QName(PackageNamespace(\"\"),\"Test\")\n" + argument
                + "constructprop QName(PackageNamespace(\"\"),\"Test\"), 1\nsetslot 1\n"
                + "getlocal1\nfindpropstrict QName(PackageNamespace(\"\"),\"Test\")\npushbyte 2\n"
                + "constructprop QName(PackageNamespace(\"\"),\"Test\"), 1\nsetslot 2\nreturnvoid\n");
        assertTrue(result.contains("public static var first:Test;"), result);
        assertTrue(result.contains("public static var second:Test;"), result);
        assertTrue(result.contains("Test.first = new Test("), result);
        assertTrue(result.contains("Test.second = new Test(2);"), result);
        Assert.assertFalse(result.contains("§§"), result);
        assertTrue(result.indexOf("Test.first =") < result.indexOf("Test.second ="), result);
    }

    @DataProvider
    public Object[][] classBindingTemporaryUses() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "classBindingTemporaryUses")
    public void testStaticFunctionsInitializedBeforeClassBinding(boolean useTemporary) throws Exception {
        String result = recompileSource("package sample { public class Test {"
                + " public static var first:Function; public static var second:Function;"
                + " public static function before():String { return \"before\"; }"
                + " public static function after():String { return \"after\"; }"
                + " public static function ping():void {} } }", null, abc -> {
                    int before = -1;
                    int after = -1;
                    for (Trait trait : abc.class_info.get(0).static_traits.traits) {
                        if (trait instanceof TraitMethodGetterSetter) {
                            String name = abc.constants.getString(trait.getName(abc).name_index);
                            if ("before".equals(name)) {
                                before = ((TraitMethodGetterSetter) trait).method_info;
                            } else if ("after".equals(name)) {
                                after = ((TraitMethodGetterSetter) trait).method_info;
                            }
                        }
                    }
                    String code = "code\ngetlocal0\npushscope\ngetglobalscope\n"
                            + "getlex QName(PackageNamespace(\"\"),\"Object\")\npushscope\n"
                            + "getlex QName(PackageNamespace(\"\"),\"Object\")\nnewclass 0\n"
                            + "dup\nnewfunction " + before + "\ninitproperty QName(PackageNamespace(\"\"),\"first\")\n"
                            + "dup\nnewfunction " + before + "\ninitproperty QName(PackageNamespace(\"\"),\"second\")\n"
                            + (useTemporary ? "dup\ncallpropvoid QName(PackageNamespace(\"\"),\"ping\"), 0\n" : "")
                            + "popscope\ninitproperty QName(PackageNamespace(\"sample\"),\"Test\")\n"
                            + "getlex QName(PackageNamespace(\"sample\"),\"Test\")\nnewfunction " + after
                            + "\ninitproperty QName(PackageNamespace(\"\"),\"first\")\nreturnvoid\n";
                    int init = abc.script_info.get(0).init_index;
                    MethodBody body = abc.findBody(init);
                    try {
                        body.setCode(ASM3Parser.parse(abc, new StringReader(code), null, body, abc.method_info.get(init)));
                    } catch (IOException | AVM2ParseException | InterruptedException ex) {
                        throw new AssertionError(ex);
                    }
                });
        Assert.assertFalse(result.contains("§§"), result);
        Assert.assertFalse(result.contains("= global"), result);
        int first = result.indexOf("public static var first:Function = function()");
        int second = result.indexOf("public static var second:Function = function()");
        int rewrite = result.indexOf("Test.first = function()");
        assertTrue(first >= 0 && second > first && rewrite > second, result);
        assertTrue(result.substring(first, second).contains("return \"before\";"), result);
        assertTrue(result.substring(rewrite).contains("return \"after\";"), result);
        if (useTemporary) {
            assertTrue(result.contains(".ping();"), result);
        } else {
            Assert.assertFalse(result.contains("_temp_"), result);
        }
    }
}
