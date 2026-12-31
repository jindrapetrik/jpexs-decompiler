/*
 * Copyright (C) 2010-2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3.0 of the License, or (at your option) any later version.
 */
package com.jpexs.decompiler.flash.helpers;

import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.AbcIndexing;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.Multiname;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.abc.types.NamespaceSet;
import com.jpexs.decompiler.flash.abc.types.traits.Trait;
import com.jpexs.decompiler.flash.abc.types.traits.TraitClass;
import com.jpexs.decompiler.flash.abc.types.traits.TraitSlotConst;
import com.jpexs.decompiler.flash.tags.ABCContainerTag;
import com.jpexs.decompiler.graph.DottedChain;
import java.io.IOException;
import java.io.OutputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.WeakHashMap;

/**
 * Source aliases for otherwise unrepresentable class member namespaces.
 * Private identities are assigned across the whole ABC, including other scripts
 * and namespace values. Only aliases used by the current script are emitted.
 */
public final class NamespaceAliases {

    private static final Map<ABC, String> IDENTITIES = new WeakHashMap<>();

    private final ABC abc;
    private final Map<Integer, DottedChain> aliases = new HashMap<>();
    private final Map<Integer, String> uris = new HashMap<>();
    private final Set<Integer> memberNamespaces = new HashSet<>();
    private final Map<DottedChain, String> declarations = new LinkedHashMap<>();
    private final Set<DottedChain> existingAliases = new HashSet<>();
    private final Set<String> normalizedUris = new HashSet<>();

    public NamespaceAliases(ABC abc, AbcIndexing abcIndex) {
        this(abc, abcIndex, -1);
    }

    public NamespaceAliases(ABC abc, AbcIndexing abcIndex, int scriptIndex) {
        this.abc = abc;
        for (int s = 0; s < abc.script_info.size(); s++) {
            for (Trait t : abc.script_info.get(s).traits.traits) {
                if (t instanceof TraitSlotConst && ((TraitSlotConst) t).isNamespace()) {
                    Namespace ns = abc.constants.getNamespace(((TraitSlotConst) t).value_index);
                    String uri = ns.getRawName(abc.constants);
                    String name = abc.constants.getString(t.getName(abc).name_index);
                    if (uri.startsWith("ffdec/private/") || name.matches("ns_public_[0-9]+(?:_[0-9]+)?")) {
                        normalizedUris.add(uri);
                    }
                }
            }
        }
        Set<Integer> selected = new TreeSet<>();
        for (int c = 0; c < abc.instance_info.size(); c++) {
            collectMembers(abc.instance_info.get(c).instance_traits.traits, selected);
            collectMembers(abc.class_info.get(c).static_traits.traits, selected);
        }
        Set<Integer> values = new TreeSet<>();
        for (MethodBody body : abc.bodies) {
            for (AVM2Instruction ins : body.getCode().code) {
                for (int i = 0; i < ins.definition.operands.length; i++) {
                    if (ins.definition.operands[i] == AVM2Code.DAT_NAMESPACE_INDEX) {
                        values.add(ins.operands[i]);
                    }
                }
            }
            collectValues(body.traits.traits, values);
        }
        for (int s = 0; s < abc.script_info.size(); s++) {
            collectValues(abc.script_info.get(s).traits.traits, values);
        }
        for (int c = 0; c < abc.instance_info.size(); c++) {
            collectValues(abc.instance_info.get(c).instance_traits.traits, values);
            collectValues(abc.class_info.get(c).static_traits.traits, values);
        }
        for (int n : values) {
            if (valid(n) && abc.constants.getNamespace(n).kind == Namespace.KIND_PRIVATE) {
                selected.add(n);
            }
        }
        memberNamespaces.addAll(selected);
        selected.addAll(values);
        String identity = null;
        Map<String, Integer> publicUris = new HashMap<>();
        Set<String> names = new HashSet<>();
        for (int n : selected) {
            if (!valid(n)) {
                continue;
            }
            Namespace ns = abc.constants.getNamespace(n);
            if (ns.kind != Namespace.KIND_PRIVATE && ns.kind != Namespace.KIND_PACKAGE
                    && !(ns.kind == Namespace.KIND_NAMESPACE && normalizedUris.contains(ns.getRawName(abc.constants)))) {
                continue;
            }
            String uri = ns.getRawName(abc.constants);
            if (ns.kind == Namespace.KIND_PRIVATE) {
                if (identity == null) {
                    identity = getAbcIdentity();
                }
                String base = "ffdec/private/" + identity + "/" + n + "/" + uri;
                uri = base;
                int suffix = 2;
                while (abcIndex.containsString(uri) || uris.containsValue(uri)) {
                    uri = base + "/" + suffix++;
                }
            } else if (publicUris.containsKey(uri)) {
                int existing = publicUris.get(uri);
                aliases.put(n, aliases.get(existing));
                uris.put(n, uri);
                continue;
            } else {
                publicUris.put(uri, n);
            }
            DottedChain existing = ns.kind == Namespace.KIND_NAMESPACE
                    ? abc.findScriptPrivateNamespace(uri, scriptIndex) : null;
            if (existing != null && !existing.isEmpty()) {
                aliases.put(n, existing);
                existingAliases.add(existing);
                uris.put(n, uri);
                continue;
            }
            String base = (ns.kind == Namespace.KIND_PRIVATE ? "ns_private_" : "ns_public_") + n;
            String name = base;
            int suffix = 2;
            while (names.contains(name) || abcIndex.containsString(name) || abc.constants.getStringId(name, false) >= 0) {
                name = base + "_" + suffix++;
            }
            names.add(name);
            aliases.put(n, DottedChain.parseNoSuffix(name));
            uris.put(n, uri);
        }
        // Package namespaces have URI identity, even with multiple pool entries
        // or a CONSTANT_Namespace entry referring to that same public namespace.
        Set<String> memberUris = new HashSet<>();
        for (int n : memberNamespaces) {
            if (abc.constants.getNamespace(n).kind != Namespace.KIND_PRIVATE) {
                memberUris.add(abc.constants.getNamespace(n).getRawName(abc.constants));
            }
        }
        for (int n = 1; n < abc.constants.getNamespaceCount(); n++) {
            Namespace ns = abc.constants.getNamespace(n);
            if (ns.kind == Namespace.KIND_PACKAGE || ns.kind == Namespace.KIND_NAMESPACE) {
                String uri = ns.getRawName(abc.constants);
                Integer original = publicUris.get(uri);
                if (original != null) {
                    aliases.put(n, aliases.get(original));
                    uris.put(n, uri);
                    if (memberUris.contains(uri)) {
                        memberNamespaces.add(n);
                    }
                }
            }
        }
    }

    private boolean valid(int n) {
        return n > 0 && n < abc.constants.getNamespaceCount();
    }

    private void collectMembers(List<Trait> traits, Set<Integer> selected) {
        Map<String, Set<Integer>> names = new HashMap<>();
        for (Trait t : traits) {
            if (t instanceof TraitClass) {
                continue;
            }
            Multiname m = t.getName(abc);
            if (!valid(m.namespace_index)) {
                continue;
            }
            names.computeIfAbsent(abc.constants.getString(m.name_index), k -> new HashSet<>()).add(m.namespace_index);
            Namespace ns = abc.constants.getNamespace(m.namespace_index);
            if (ns.kind == Namespace.KIND_PACKAGE && !ns.getRawName(abc.constants).isEmpty()) {
                selected.add(m.namespace_index);
            } else if (ns.kind == Namespace.KIND_NAMESPACE && normalizedUris.contains(ns.getRawName(abc.constants))) {
                selected.add(m.namespace_index);
            }
        }
        for (Set<Integer> namespaces : names.values()) {
            int privateCount = 0;
            for (int n : namespaces) {
                if (abc.constants.getNamespace(n).kind == Namespace.KIND_PRIVATE) {
                    privateCount++;
                }
            }
            if (privateCount > 1) {
                for (int n : namespaces) {
                    if (abc.constants.getNamespace(n).kind == Namespace.KIND_PRIVATE) {
                        selected.add(n);
                    }
                }
            }
        }
    }

    private void collectValues(List<Trait> traits, Set<Integer> values) {
        for (Trait t : traits) {
            if (t instanceof TraitSlotConst && ((TraitSlotConst) t).isNamespace()) {
                values.add(((TraitSlotConst) t).value_index);
            }
        }
    }

    private String getAbcIdentity() {
        synchronized (IDENTITIES) {
            String existing = IDENTITIES.get(abc);
            if (existing != null) {
                return existing;
            }
            String identity = calculateAbcIdentity();
            IDENTITIES.put(abc, identity);
            return identity;
        }
    }

    private String calculateAbcIdentity() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            abc.saveToStream(new DigestOutputStream(new OutputStream() {
                @Override
                public void write(int b) {
                }

                @Override
                public void write(byte[] bytes, int offset, int length) {
                }
            }, digest));
            StringBuilder id = new StringBuilder();
            for (byte b : digest.digest()) {
                id.append(String.format("%02x", b & 0xff));
            }
            List<ABCContainerTag> abcs = abc.getSwf().getAbcList();
            for (int i = 0; i < abcs.size(); i++) {
                if (abcs.get(i).getABC() == abc) {
                    id.append('/').append(i);
                    break;
                }
            }
            return id.toString();
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Cannot identify ABC namespaces", ex);
        }
    }

    public DottedChain getAlias(int namespaceIndex) {
        DottedChain alias = aliases.get(namespaceIndex);
        if (alias != null && !existingAliases.contains(alias)) {
            declarations.put(alias, uris.get(namespaceIndex));
        }
        return alias;
    }

    public DottedChain getMemberAlias(int namespaceIndex) {
        return memberNamespaces.contains(namespaceIndex) ? getAlias(namespaceIndex) : null;
    }

    public DottedChain getMemberAlias(Multiname multiname) {
        int n = multiname.namespace_index;
        if (n == 0) {
            NamespaceSet set = multiname.getNamespaceSet(abc.constants);
            if (set == null || set.namespaces.length != 1) {
                return null;
            }
            n = set.namespaces[0];
        }
        return getMemberAlias(n);
    }

    public String getUri(int namespaceIndex) {
        return uris.get(namespaceIndex);
    }

    public Map<DottedChain, String> getDeclarations() {
        return declarations;
    }

    /**
     * Open converted namespaces only in the method whose multinames used them.
     * Opening the union at class scope could make unrelated dynamic lookups
     * ambiguous after several private namespace scopes have been combined.
     */
    public void writeUses(MethodBody body, GraphTextWriter writer) {
        Set<DottedChain> uses = new LinkedHashSet<>();
        for (AVM2Instruction ins : body.getCode().code) {
            for (int i = 0; i < ins.definition.operands.length; i++) {
                if (ins.definition.operands[i] == AVM2Code.DAT_MULTINAME_INDEX) {
                    Multiname m = abc.constants.getMultiname(ins.operands[i]);
                    if (m == null) {
                        continue;
                    }
                    NamespaceSet set = m.getNamespaceSet(abc.constants);
                    if (set != null && set.namespaces.length > 1) {
                        for (int n : set.namespaces) {
                            DottedChain alias = getMemberAlias(n);
                            if (alias != null) {
                                uses.add(alias);
                            }
                        }
                    }
                }
            }
        }
        for (DottedChain alias : uses) {
            writer.appendNoHilight("use namespace " + alias.getLast() + ";").newLine();
        }
    }

    /**
     * Keep references in scripts not being replaced bound to the converted
     * namespace too. The caller restores these entries on compilation failure.
     */
    public Map<Namespace, Namespace> normalizePrivateNamespaces(Set<String> declaredUris) {
        Map<Namespace, Namespace> originals = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> entry : uris.entrySet()) {
            Namespace ns = abc.constants.getNamespace(entry.getKey());
            if (ns.kind == Namespace.KIND_PRIVATE && declaredUris.contains(entry.getValue())) {
                originals.put(ns, new Namespace(ns.kind, ns.name_index));
                ns.kind = Namespace.KIND_NAMESPACE;
                ns.name_index = abc.constants.getStringId(entry.getValue(), true);
            }
        }
        return originals;
    }
}
