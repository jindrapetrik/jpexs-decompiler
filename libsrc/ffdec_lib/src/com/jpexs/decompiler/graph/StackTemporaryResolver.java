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
package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.flash.action.model.FunctionActionItem;
import com.jpexs.decompiler.flash.action.model.clauses.ClassActionItem;
import com.jpexs.decompiler.flash.action.model.clauses.WithActionItem;
import com.jpexs.decompiler.flash.ecma.Undefined;
import com.jpexs.decompiler.graph.model.AndItem;
import com.jpexs.decompiler.graph.model.BinaryOpItem;
import com.jpexs.decompiler.graph.model.BreakItem;
import com.jpexs.decompiler.graph.model.ContinueItem;
import com.jpexs.decompiler.graph.model.DefaultItem;
import com.jpexs.decompiler.graph.model.DoWhileItem;
import com.jpexs.decompiler.graph.model.DuplicateSourceItem;
import com.jpexs.decompiler.graph.model.ExitItem;
import com.jpexs.decompiler.graph.model.ForItem;
import com.jpexs.decompiler.graph.model.GotoItem;
import com.jpexs.decompiler.graph.model.IfItem;
import com.jpexs.decompiler.graph.model.LoopItem;
import com.jpexs.decompiler.graph.model.OrItem;
import com.jpexs.decompiler.graph.model.PopItem;
import com.jpexs.decompiler.graph.model.PushItem;
import com.jpexs.decompiler.graph.model.SetTemporaryItem;
import com.jpexs.decompiler.graph.model.SwitchItem;
import com.jpexs.decompiler.graph.model.TemporaryItem;
import com.jpexs.decompiler.graph.model.TernarOpItem;
import com.jpexs.decompiler.graph.model.TrueItem;
import com.jpexs.decompiler.graph.model.WhileItem;
import com.jpexs.helpers.Reference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Materializes operand stack values that still cross statements after graph
 * structuring. Each depth has one temporary shared by all incoming paths.
 */
public final class StackTemporaryResolver {

    private static final int EMPTY_STACK = -1;

    private static final class Step {
        final GraphTargetItem item;
        final List<GraphTargetItem> commands;
        final int index;
        final int rootIndex;
        final List<Step> next = new ArrayList<>();
        int depth = -1;
        boolean unsupported;
        boolean usedAsValue;

        Step(GraphTargetItem item, List<GraphTargetItem> commands, int index, int rootIndex) {
            this.item = item;
            this.commands = commands;
            this.index = index;
            this.rootIndex = rootIndex;
        }

        void link(Step target) {
            if (target != null) {
                next.add(target);
            }
        }
    }

    private final Map<Long, Step> breaks = new HashMap<>();
    private final Map<Long, Step> continues = new HashMap<>();
    private final Map<Step, Integer> pushes = new IdentityHashMap<>();
    private final Map<PopItem, Integer> pops = new IdentityHashMap<>();
    private final Set<Step> discards = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Integer> readSlots = new HashSet<>();
    private final Graph graph;

    private StackTemporaryResolver(Graph graph) {
        this.graph = graph;
    }

    static void resolve(Graph graph, List<GraphTargetItem> commands, Reference<Integer> maxTempIndex,
            Predicate<String> nameInUse) {
        if (commands.stream().noneMatch(StackTemporaryResolver::containsUnresolvedPop)) {
            return;
        }
        StackTemporaryResolver resolver = new StackTemporaryResolver(graph);
        Step end = new Step(null, null, -1, -1);
        Step entry = resolver.build(commands, end, -1);
        if (resolver.analyze(entry) && !resolver.pops.isEmpty()) {
            resolver.rewrite(graph.dialect, commands, maxTempIndex, nameInUse);
        }
    }

    private Step build(List<GraphTargetItem> commands, Step next, int rootIndex) {
        return build(commands, next, rootIndex, false);
    }

    private Step build(List<GraphTargetItem> commands, Step next, int rootIndex, boolean lastUsedAsValue) {
        if (commands == null) {
            return next;
        }
        for (int i = commands.size() - 1; i >= 0; i--) {
            GraphTargetItem item = commands.get(i);
            Step step = new Step(item, commands, i, rootIndex < 0 ? i : rootIndex);
            step.usedAsValue = lastUsedAsValue && i == commands.size() - 1;
            int root = step.rootIndex;
            if (item instanceof IfItem) {
                IfItem branch = (IfItem) item;
                step.link(build(branch.onTrue, next, root));
                step.link(build(branch.onFalse, next, root));
            } else if (item instanceof SwitchItem) {
                buildSwitch(step, (SwitchItem) item, next);
            } else if (item instanceof WhileItem || item instanceof DoWhileItem || item instanceof ForItem) {
                step = buildLoop(step, (LoopItem) item, next);
            } else if (item instanceof BreakItem) {
                long loop = ((BreakItem) item).loopId;
                step.unsupported = !breaks.containsKey(loop);
                step.link(breaks.get(loop));
            } else if (item instanceof ContinueItem) {
                long loop = ((ContinueItem) item).loopId;
                step.unsupported = !continues.containsKey(loop);
                step.link(continues.get(loop));
            } else if (item instanceof GotoItem) {
                GotoItem jump = (GotoItem) item;
                step.unsupported = jump.targetCommands == null || jump.labelName != null;
                step.link(build(jump.targetCommands, next, root));
            } else if (!(item instanceof ExitItem)) {
                if ((item instanceof Block && !(item instanceof ClassActionItem)) || item instanceof WithActionItem) {
                    // A shared stack inside with/try or a transfer out of an
                    // unmodeled block cannot be inferred from its block header.
                    step.unsupported = contains(item, sub -> isStackOperation(sub)
                            || sub instanceof BreakItem || sub instanceof ContinueItem || sub instanceof GotoItem);
                }
                step.link(next);
            }
            next = step;
        }
        return next;
    }

    private void buildSwitch(Step step, SwitchItem item, Step next) {
        breaks.put(item.loop.id, next);
        Step[] cases = new Step[item.caseCommands.size()];
        Step following = next;
        for (int i = cases.length - 1; i >= 0; i--) {
            cases[i] = build(item.caseCommands.get(i), following, step.rootIndex);
            following = cases[i];
        }
        for (int index : item.valuesMapping) {
            if (index < 0 || index >= cases.length) {
                step.unsupported = true;
                break;
            }
            step.link(cases[index]);
        }
        if (item.caseValues.stream().noneMatch(DefaultItem.class::isInstance)) {
            step.link(next);
        }
        // Case labels are evaluated conditionally and in dispatch order.
        step.unsupported |= item.caseValues.stream().anyMatch(value -> contains(value, StackTemporaryResolver::isStackOperation));
        breaks.remove(item.loop.id);
    }

    private Step buildLoop(Step step, LoopItem item, Step next) {
        int root = step.rootIndex;
        breaks.put(item.loop.id, next);
        Step entry;
        if (item instanceof DoWhileItem) {
            DoWhileItem loop = (DoWhileItem) item;
            continues.put(item.loop.id, step);
            entry = build(loop.commands, step, root);
            step.link(entry);
            if (!(loop.expression instanceof TrueItem)) {
                step.link(next);
            }
        } else if (item instanceof ForItem) {
            ForItem loop = (ForItem) item;
            continues.put(item.loop.id, step);
            Step update = build(loop.finalCommands, step, root);
            continues.put(item.loop.id, update);
            step.link(build(loop.commands, update, root));
            if (loop.expression != null && !(loop.expression instanceof TrueItem)) {
                step.link(next);
            }
            entry = build(loop.firstCommands, step, root);
        } else {
            WhileItem loop = (WhileItem) item;
            Step condition = build(loop.expression, step, root, true);
            continues.put(item.loop.id, condition);
            step.link(build(loop.commands, condition, root));
            if (loop.expression.isEmpty() || !(loop.expression.get(loop.expression.size() - 1) instanceof TrueItem)) {
                step.link(next);
            }
            entry = condition;
        }
        breaks.remove(item.loop.id);
        continues.remove(item.loop.id);
        return entry;
    }

    private boolean analyze(Step entry) {
        Deque<Step> pending = new ArrayDeque<>();
        Map<GraphTargetItem, Integer> pushSlots = new IdentityHashMap<>();
        entry.depth = 0;
        pending.add(entry);
        while (!pending.isEmpty()) {
            Step step = pending.remove();
            int depth = step.depth;
            GraphTargetItem item = step.item;
            if (step.unsupported) {
                return false;
            }
            List<PopItem> reads = new ArrayList<>();
            if (isUnresolvedPop(item)) {
                reads.add((PopItem) item);
                if (!step.usedAsValue && depth > 0) {
                    discards.add(step);
                }
            } else if (item != null && !(item instanceof WhileItem)) {
                if (!collectPops(item, reads)) {
                    return false;
                }
            }
            reads.sort(Comparator.comparingLong(pop -> pop.order));
            for (PopItem pop : reads) {
                if (depth == 0 && !graph.useUndefinedOnStackUnderflow()) {
                    return false;
                }
                int slot = depth == 0 ? EMPTY_STACK : --depth;
                Integer previous = pops.putIfAbsent(pop, slot);
                if (previous != null && previous != slot) {
                    return false;
                }
                if (slot != EMPTY_STACK && !discards.contains(step)) {
                    readSlots.add(slot);
                }
            }
            if (item instanceof PushItem) {
                Integer previous = pushSlots.putIfAbsent(item, depth);
                if (previous != null && previous != depth) {
                    return false;
                }
                pushes.put(step, depth++);
            }
            for (Step target : step.next) {
                if (target.depth == -1) {
                    target.depth = depth;
                    pending.add(target);
                } else if (target.depth != depth && target.item != null) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean collectPops(GraphTargetItem item, List<PopItem> pops) {
        if (hasConditionalStackOperations(item)) {
            return false;
        }
        Set<GraphTargetItem> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean[] valid = {true};
        visitExpressionChildren(item, new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem child) {
                if (child == null || !seen.add(child)) {
                    return true;
                }
                if (isUnresolvedPop(child)) {
                    pops.add((PopItem) child);
                } else if (child instanceof PushItem || hasConditionalStackOperations(child)) {
                    valid[0] = false;
                } else {
                    visitExpressionChildren(child, this);
                }
                return true;
            }
        });
        return valid[0];
    }

    private void visitExpressionChildren(GraphTargetItem item, GraphTargetVisitorInterface visitor) {
        if (item instanceof DuplicateSourceItem) {
            DuplicateSourceItem source = (DuplicateSourceItem) item;
            if (source.tempIndex > 0 && !source.declaration) {
                return;
            }
        }
        List<GraphTargetItem> printed = graph.getPrintedChildren(item);
        if (printed == null) {
            item.visitNoBlock(visitor);
        } else {
            visitor.visitAll(printed);
        }
    }

    private static boolean isStackOperation(GraphTargetItem item) {
        return item instanceof PushItem || isUnresolvedPop(item);
    }

    private static boolean isUnresolvedPop(GraphTargetItem item) {
        return item instanceof PopItem && ((PopItem) item).resolvedValue == null;
    }

    /**
     * Checks whether the item reads an operand that is still on the stack.
     *
     * @param item Item to check
     * @return True if the item contains an unresolved pop
     */
    public static boolean containsUnresolvedPop(GraphTargetItem item) {
        return contains(item, StackTemporaryResolver::isUnresolvedPop);
    }

    private static boolean hasConditionalStackOperations(GraphTargetItem item) {
        // The left operand and the ternary condition always run.
        if (item instanceof AndItem || item instanceof OrItem) {
            return contains(((BinaryOpItem) item).rightSide, StackTemporaryResolver::isStackOperation);
        }
        if (item instanceof TernarOpItem) {
            TernarOpItem ternary = (TernarOpItem) item;
            return contains(ternary.onTrue, StackTemporaryResolver::isStackOperation)
                    || contains(ternary.onFalse, StackTemporaryResolver::isStackOperation);
        }
        return false;
    }

    private static boolean contains(GraphTargetItem item, Predicate<GraphTargetItem> match) {
        Set<GraphTargetItem> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean[] found = {false};
        new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem child) {
                if (child != null && !found[0] && seen.add(child)) {
                    found[0] = match.test(child);
                    if (child instanceof FunctionActionItem || child instanceof ClassActionItem) {
                        child.visitNoBlock(this);
                    } else {
                        child.visit(this);
                    }
                }
                return !found[0];
            }
        }.visit(item);
        return found[0];
    }

    private void rewrite(GraphTargetDialect dialect, List<GraphTargetItem> commands, Reference<Integer> maxTempIndex,
            Predicate<String> nameInUse) {
        Map<Integer, Step> firstPush = new TreeMap<>();
        pushes.forEach((step, slot) -> {
            if (readSlots.contains(slot)) {
                firstPush.merge(slot, step, (a, b) -> a.rootIndex <= b.rootIndex ? a : b);
            }
        });
        Map<Integer, Integer> tempIndices = new HashMap<>();
        Map<Integer, List<GraphTargetItem>> declarations = new HashMap<>();
        for (Map.Entry<Integer, Step> entry : firstPush.entrySet()) {
            int index = maxTempIndex.getVal();
            do {
                index++;
            } while (nameInUse.test("_temp_" + index));
            maxTempIndex.setVal(index);
            tempIndices.put(entry.getKey(), index);
            Step first = entry.getValue();
            if (first.commands != commands) {
                SetTemporaryItem declaration = new SetTemporaryItem(dialect, null, null, null, index, "push", 0);
                declaration.declaration = true;
                declarations.computeIfAbsent(first.rootIndex, key -> new ArrayList<>()).add(declaration);
            }
        }
        pops.forEach((pop, slot) -> {
            if (slot == EMPTY_STACK) {
                pop.resolvedValue = dialect.valToItem(Undefined.INSTANCE);
            } else if (readSlots.contains(slot)) {
                pop.resolvedValue = new TemporaryItem(dialect, pop.getSrc(), pop.getLineStartItem(), TypeItem.UNBOUNDED, tempIndices.get(slot));
            }
        });
        Map<List<GraphTargetItem>, Map<Integer, GraphTargetItem>> edits = new IdentityHashMap<>();
        for (Map.Entry<Step, Integer> entry : pushes.entrySet()) {
            Step step = entry.getKey();
            PushItem push = (PushItem) step.item;
            int slot = entry.getValue();
            GraphTargetItem replacement = push.value;
            if (readSlots.contains(slot)) {
                SetTemporaryItem set = new SetTemporaryItem(dialect, push.getSrc(), push.getLineStartItem(), push.value,
                        tempIndices.get(slot), "push", 1);
                set.declaration = step.commands == commands && firstPush.get(slot) == step;
                replacement = set;
            }
            edits.computeIfAbsent(step.commands, key -> new HashMap<>()).put(step.index, replacement);
        }
        for (Step step : discards) {
            edits.computeIfAbsent(step.commands, key -> new HashMap<>()).put(step.index, null);
        }
        edits.putIfAbsent(commands, Collections.emptyMap());
        edits.forEach((list, replacements) -> {
            for (int i = list.size() - 1; i >= 0; i--) {
                if (replacements.containsKey(i)) {
                    GraphTargetItem replacement = replacements.get(i);
                    if (replacement == null) {
                        list.remove(i);
                    } else {
                        list.set(i, replacement);
                    }
                }
                if (list == commands && declarations.containsKey(i)) {
                    list.addAll(i, declarations.get(i));
                }
            }
        });
    }
}
