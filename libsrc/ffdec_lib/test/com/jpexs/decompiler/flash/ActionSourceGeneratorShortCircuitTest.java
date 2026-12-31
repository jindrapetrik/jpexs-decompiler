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

import com.jpexs.decompiler.flash.action.Action;
import com.jpexs.decompiler.flash.action.LocalDataArea;
import com.jpexs.decompiler.flash.action.parser.script.ActionScript2Parser;
import com.jpexs.decompiler.flash.action.swf1.ActionStop;
import com.jpexs.decompiler.flash.action.swf4.ActionIf;
import com.jpexs.decompiler.flash.action.swf4.ActionJump;
import com.jpexs.decompiler.flash.action.swf5.ActionPushDuplicate;
import com.jpexs.decompiler.flash.action.swf5.ActionStoreRegister;
import com.jpexs.decompiler.flash.tags.DoActionTag;
import com.jpexs.helpers.utf8.Utf8Helper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ActionSourceGeneratorShortCircuitTest {

    private List<Action> compile(int version, String source) throws Exception {
        SWF swf = new SWF();
        swf.version = version;
        return new ActionScript2Parser(swf, new DoActionTag(swf)).actionsFromString(source, Utf8Helper.charsetName);
    }

    private void assertValidBranches(int version, List<Action> actions) throws Exception {
        Set<Action> identities = Collections.newSetFromMap(new IdentityHashMap<Action, Boolean>());
        for (Action action : actions) {
            Assert.assertTrue(identities.add(action), "Action instance reused in duplicated code");
        }
        SWF swf = new SWF();
        swf.version = version;
        byte[] bytes = Action.actionsToBytes(actions, false, version);
        SWFInputStream input = new SWFInputStream(swf, bytes);
        List<Long> boundaries = new ArrayList<>();
        List<Long> targets = new ArrayList<>();
        while (input.available() > 0) {
            boundaries.add(input.getPos());
            Action action = input.readAction();
            Assert.assertNotNull(action);
            if (action instanceof ActionIf) {
                targets.add(input.getPos() + ((ActionIf) action).getJumpOffset());
            } else if (action instanceof ActionJump) {
                targets.add(input.getPos() + ((ActionJump) action).getJumpOffset());
            }
        }
        boundaries.add((long) bytes.length);
        Assert.assertTrue(boundaries.containsAll(targets), "Invalid jump target in SWF " + version);
    }

    @DataProvider(name = "versionsAndOperators")
    public Object[][] versionsAndOperators() {
        return new Object[][]{{4, "&&"}, {4, "||"}, {5, "&&"}, {5, "||"}, {7, "&&"}, {7, "||"}};
    }

    @Test(dataProvider = "versionsAndOperators")
    public void repeatsEntireCommaOperandOnlyInSwf4(int version, String operator) throws Exception {
        List<Action> actions = compile(version,
                "a = \"1\"; if ((stop(), a = \"2\", a == \"1\") " + operator + " a == \"3\") { trace(\"xx\"); }");
        List<Integer> stops = new ArrayList<>();
        int duplicates = 0;
        for (int i = 0; i < actions.size(); i++) {
            if (actions.get(i) instanceof ActionStop) {
                stops.add(i);
            } else if (actions.get(i) instanceof ActionPushDuplicate) {
                duplicates++;
            }
        }
        Assert.assertEquals(stops.size(), version == 4 ? 2 : 1);
        Assert.assertEquals(duplicates, version == 4 ? 0 : 1);
        if (version == 4) {
            int first = stops.get(0);
            int second = stops.get(1);
            Assert.assertEquals(Action.actionsToBytes(actions.subList(first, second), false, version),
                    Action.actionsToBytes(actions.subList(second, second + second - first), false, version));
        }
        assertValidBranches(version, actions);
    }

    @Test(dataProvider = "versionsAndOperators")
    public void duplicatesNestedBranchesWithValidTargets(int version, String operator) throws Exception {
        for (String left : new String[]{"(flag ? a < 0 : b < 0)", "(a < 0 && b < 0)", "(a < 0 || b < 0)"}) {
            List<Action> actions = compile(version, "if (" + left + " " + operator + " c < 0) { result = 1; } else { result = 0; }");
            Assert.assertEquals(actions.stream().anyMatch(action -> action instanceof ActionPushDuplicate), version >= 5);
            assertValidBranches(version, actions);
        }
    }

    @DataProvider(name = "evaluationCases")
    public Object[][] evaluationCases() {
        List<Object[]> cases = new ArrayList<>();
        for (int version : new int[]{4, 5, 7}) {
            for (String operator : new String[]{"&&", "||"}) {
                for (boolean left : new boolean[]{false, true}) {
                    for (boolean right : new boolean[]{false, true}) {
                        cases.add(new Object[]{version, operator, left, right});
                    }
                }
            }
        }
        return cases.toArray(new Object[cases.size()][]);
    }

    @Test(dataProvider = "evaluationCases")
    public void evaluatesOperandsAccordingToTargetVersion(int version, String operator, boolean left, boolean right) throws Exception {
        List<Action> actions = compile(version, "leftCount = 0; rightCount = 0;"
                + "if ((leftCount += 7, left < 0) " + operator + " (rightCount += 7, right < 0))"
                + " { result = \"1\"; } else { result = \"0\"; }");
        Action.setActionsAddresses(actions, 0);
        LocalDataArea local = new LocalDataArea(null);
        local.localVariables.put("left", left ? -1L : 1L);
        local.localVariables.put("right", right ? -1L : 1L);
        int steps = 0;
        for (int ip = 0; ip < actions.size();) {
            Assert.assertTrue(++steps < 1000, "Compiled short-circuit expression did not terminate");
            Action action = actions.get(ip);
            if (action.isExit()) {
                break;
            }
            local.jump = null;
            if (action instanceof ActionStoreRegister) {
                local.localRegisters.put(((ActionStoreRegister) action).registerNumber, local.stack.peek());
            } else {
                Assert.assertTrue(action.execute(local), action.toString());
            }
            ip = local.jump == null ? ip + 1 : Action.adr2ip(actions, local.jump);
        }
        boolean and = operator.equals("&&");
        Assert.assertEquals(local.localVariables.get("result"), (and ? left && right : left || right) ? "1" : "0");
        Assert.assertEquals(((Number) local.localVariables.get("leftCount")).doubleValue(), version == 4 ? 14d : 7d);
        Assert.assertEquals(((Number) local.localVariables.get("rightCount")).doubleValue(), (and ? left : !left) ? 7d : 0d);
        Assert.assertTrue(local.stack.isEmpty(), "Compiled expression left values on the stack");
    }
}
