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
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.avm2.model.NameSpaceAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.NewObjectAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.StringAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.AVM2SourceGenerator;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3Parser;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.NamespacedAVM2Item;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.Multiname;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ActionScript3RuntimeNamespaceTest {

    @BeforeClass
    public void init() {
        if (Configuration.getPlayerSWC() == null) {
            Configuration.playerLibLocation.set(new File("../../dist/flashlib/playerglobal32_0.swc").getAbsolutePath());
        }
    }

    private ABC compile(String body) throws Exception {
        SWF swf = new SWF();
        DoABC2Tag tag = new DoABC2Tag(swf);
        swf.addTag(tag);
        ABC abc = tag.getABC();
        swf.getAbcIndex().selectAbc(abc);
        new ActionScript3Parser(swf.getAbcIndex()).addScript(
                "package { public class Test { "
                + "public function run(obj:Object, ns:Namespace, key:String, value:*, times:int):* { " + body + " } "
                + "private function makeObject():Object { return {}; } "
                + "private function nextName():String { return 'key'; } "
                + "private function nextValue():int { return 1; } "
                + "} }", "Test.as", 0, 0, null, abc);
        return abc;
    }

    @DataProvider(name = "computedNamespaceAccesses")
    public Object[][] computedNamespaceAccesses() {
        return new Object[][]{
            {"obj.ns::[key] = value; return null;"},
            {"return obj.ns::[key] = value;"},
            {"obj.ns::[key]; return null;"},
            {"return obj.ns::[key];"},
            {"obj.ns::[key](value); return null;"},
            {"return obj.ns::[key](value);"},
            {"return new obj.ns::[key](value);"},
            {"while (times-- > 0) { obj.ns::[key] = value; } return null;"},
            {"ns::[key] = value; return null;"},
            {"return ns::[key] = value;"},
            {"return ns::[key];"},
            {"return ns::[key](value);"},
            {"return new ns::[key](value);"},
            {"obj.ns::fixed = value; return null;"},
            {"return obj.ns::fixed;"}
        };
    }

    @Test(dataProvider = "computedNamespaceAccesses")
    public void testBalancedOperandStack(String source) throws Exception {
        ABC abc = compile(source);
        MethodBody body = abc.findBody(abc.findMethodInfoByName(0, "run"));
        assertBalanced(abc, body);
    }

    @Test
    public void testObjectNameAndValueAreEvaluatedOnceInOrder() throws Exception {
        ABC abc = compile("makeObject().ns::[nextName()] = nextValue(); return null;");
        MethodBody body = abc.findBody(abc.findMethodInfoByName(0, "run"));
        List<String> calls = new ArrayList<>();
        for (AVM2Instruction ins : body.getCode().code) {
            if (ins.definition.instructionCode == AVM2Instructions.CallProperty
                    || ins.definition.instructionCode == AVM2Instructions.CallPropVoid) {
                Multiname name = abc.constants.getMultiname(ins.operands[0]);
                calls.add(abc.constants.getString(name.name_index));
            }
        }
        assertEquals(calls, Arrays.asList("makeObject", "nextName", "nextValue"));
        assertBalanced(abc, body);
    }

    @DataProvider(name = "deleteAccesses")
    public Object[][] deleteAccesses() {
        return new Object[][]{{false, false}, {false, true}, {true, false}, {true, true}};
    }

    @Test(dataProvider = "deleteAccesses")
    public void testDeleteGeneratorStack(boolean explicitObject, boolean needsReturn) throws Exception {
        SWF swf = new SWF();
        DoABC2Tag tag = new DoABC2Tag(swf);
        swf.addTag(tag);
        ABC abc = tag.getABC();
        swf.getAbcIndex().selectAbc(abc);
        int ns = abc.constants.getNamespaceId(Namespace.KIND_NAMESPACE, "urn:test", 0, true);
        NamespacedAVM2Item property = new NamespacedAVM2Item(new NameSpaceAVM2Item(null, null, ns), null,
                new StringAVM2Item(null, null, "key"),
                explicitObject ? new NewObjectAVM2Item(null, null, new ArrayList<>()) : null,
                false, new ArrayList<>(), null);
        AVM2SourceGenerator generator = new AVM2SourceGenerator(swf.getAbcIndex());
        List<AVM2Instruction> instructions = generator.toInsList(property.toSource(
                new SourceGeneratorLocalData(new HashMap<>(), 0, false, 0), generator,
                needsReturn, false, new ArrayList<>(), true, false));
        instructions.add(new AVM2Instruction(0, needsReturn ? AVM2Instructions.ReturnValue : AVM2Instructions.ReturnVoid, null));
        MethodBody body = new MethodBody();
        body.setCode(new AVM2Code(new ArrayList<>(instructions)));
        assertBalanced(abc, body);
    }

    private void assertBalanced(ABC abc, MethodBody body) throws Exception {
        AVM2Code code = body.getCode();
        Queue<int[]> pending = new ArrayDeque<>();
        pending.add(new int[]{0, 0});
        Map<Integer, Integer> depths = new HashMap<>();
        while (!pending.isEmpty()) {
            int[] state = pending.remove();
            int pos = state[0];
            int depth = state[1];
            AVM2Instruction ins = code.code.get(pos);
            String location = "at " + ins.getAddress() + ": " + ins;
            Integer previous = depths.putIfAbsent(pos, depth);
            if (previous != null) {
                assertEquals(depth, previous.intValue(), "Stack depths differ " + location);
                continue;
            }
            int pop = ins.definition.getStackPopCount(ins, abc);
            int push = ins.definition.getStackPushCount(ins, abc);
            assertTrue(depth >= pop, "Stack underflow " + location);
            int after = depth - pop + push;
            if (ins.isExit()) {
                assertEquals(after, 0, "Value left on stack " + location);
            } else if (ins.isJump() || ins.isBranch()) {
                pending.add(new int[]{code.adr2pos(ins.getTargetAddress()), after});
                if (!ins.isJump()) {
                    pending.add(new int[]{pos + 1, after});
                }
            } else if (pos + 1 < code.code.size()) {
                pending.add(new int[]{pos + 1, after});
            }
        }
    }
}
