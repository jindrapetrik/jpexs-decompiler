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

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * Represents a path in a graph.
 *
 * @author JPEXS
 */
public class GraphPath implements Serializable {

    private static final long serialVersionUID = -242416190069305882L;

    // Keep the flat serialized form. In memory, branches share their prefixes.
    private List<Integer> branchIps;
    private List<Integer> branchIndices;
    private transient Branch tail;

    /**
     * Name of the root.
     */
    public final String rootName;

    private static final class Branch {
        final Branch previous;
        final Integer ip;
        final Integer index;
        final int length;
        final int ipHash;
        final int indexHash;

        Branch(Branch previous, Integer ip, Integer index) {
            this.previous = previous;
            this.ip = ip;
            this.index = index;
            length = previous == null ? 1 : previous.length + 1;
            ipHash = 23 * (previous == null ? 5 : previous.ipHash) + Objects.hashCode(ip);
            indexHash = 23 * (previous == null ? 5 : previous.indexHash) + Objects.hashCode(index);
        }
    }

    /**
     * Constructs a path from the given branch IPs and indices.
     *
     * @param rootName Root name
     * @param branchIps Branch IPs
     * @param branchIndices Branch indices
     */
    public GraphPath(String rootName, List<Integer> branchIps, List<Integer> branchIndices) {
        this(rootName, buildTail(branchIps, branchIndices));
    }

    /**
     * Constructs a path from the given branch IPs and indices.
     *
     * @param branchIps Branch IPs
     * @param branchIndices Branch indices
     */
    public GraphPath(List<Integer> branchIps, List<Integer> branchIndices) {
        this("", branchIps, branchIndices);
    }

    /**
     * Constructs an empty path.
     */
    public GraphPath() {
        this("");
    }

    /**
     * Constructs an empty path with the given root name.
     *
     * @param rootName Root name
     */
    public GraphPath(String rootName) {
        this(rootName, null);
    }

    private GraphPath(String rootName, Branch tail) {
        this.rootName = rootName;
        this.tail = tail;
    }

    /**
     * Checks whether this path begins with the given branches.
     *
     * @param p Path
     * @return True if the path starts with the given path
     */
    public boolean startsWith(GraphPath p) {
        return p.length() <= length() && sameBranches(branchAtLength(p.length()), p.tail);
    }

    /**
     * Returns the prefix of this path with the given length.
     *
     * @param len Length
     * @return Parent path
     */
    public GraphPath parent(int len) {
        return new GraphPath(rootName, branchAtLength(Math.max(0, len)));
    }

    /**
     * Extends this path by one branch.
     *
     * @param branchIndex Branch index
     * @param codePos Code position
     * @return Extended path
     */
    public GraphPath sub(int branchIndex, int codePos) {
        return new GraphPath(rootName, new Branch(tail, codePos, branchIndex));
    }

    /**
     * @return Number of branches in this path
     */
    public int length() {
        return tail == null ? 0 : tail.length;
    }

    /**
     * @param index Index
     * @return Branch index
     */
    public int get(int index) {
        return branchAtIndex(index).index;
    }

    /**
     * @param index Index
     * @return Branch IP
     */
    public int getKey(int index) {
        return branchAtIndex(index).ip;
    }

    private Branch branchAtIndex(int index) {
        if (index < 0 || index >= length()) {
            throw new IndexOutOfBoundsException("Branch index: " + index);
        }
        return branchAtLength(index + 1);
    }

    private Branch branchAtLength(int len) {
        int depth = length();
        if (len > depth) {
            throw new IndexOutOfBoundsException("Path length: " + len);
        }
        Branch branch = tail;
        for (; depth > len; depth--) {
            branch = branch.previous;
        }
        return branch;
    }

    @Override
    public int hashCode() {
        int hash = 5;
        hash = 23 * hash + (tail == null ? 0 : tail.ipHash);
        hash = 23 * hash + (tail == null ? 0 : tail.indexHash);
        return 23 * hash + Objects.hashCode(rootName);
    }

    @Override
    public boolean equals(Object obj) {
        if (obj == null || getClass() != obj.getClass()) {
            return false;
        }
        GraphPath other = (GraphPath) obj;
        return length() == other.length() && Objects.equals(rootName, other.rootName)
                && sameBranches(tail, other.tail);
    }

    private static boolean sameBranches(Branch first, Branch second) {
        while (first != second) {
            if (!Objects.equals(first.ip, second.ip) || !Objects.equals(first.index, second.index)) {
                return false;
            }
            first = first.previous;
            second = second.previous;
        }
        return true;
    }

    @Override
    public String toString() {
        if (tail == null) {
            return rootName;
        }
        StringBuilder text = new StringBuilder().append(rootName);
        for (Branch branch : branchesInOrder()) {
            text.append('/').append(branch.ip).append(':').append(branch.index);
        }
        return text.toString();
    }

    private Branch[] branchesInOrder() {
        Branch[] branches = new Branch[length()];
        for (Branch branch = tail; branch != null; branch = branch.previous) {
            branches[branch.length - 1] = branch;
        }
        return branches;
    }

    private static Branch buildTail(List<Integer> ips, List<Integer> indices) {
        Branch tail = null;
        Iterator<Integer> index = indices.iterator();
        for (Integer ip : ips) {
            tail = new Branch(tail, ip, index.next());
        }
        return tail;
    }

    private void writeObject(ObjectOutputStream stream) throws IOException {
        List<Integer> ips = new ArrayList<>(length());
        List<Integer> indices = new ArrayList<>(length());
        for (Branch branch : branchesInOrder()) {
            ips.add(branch.ip);
            indices.add(branch.index);
        }
        ObjectOutputStream.PutField fields = stream.putFields();
        fields.put("rootName", rootName);
        fields.put("branchIps", ips);
        fields.put("branchIndices", indices);
        stream.writeFields();
    }

    private void readObject(ObjectInputStream stream) throws IOException, ClassNotFoundException {
        stream.defaultReadObject();
        tail = buildTail(branchIps, branchIndices);
        branchIps = null;
        branchIndices = null;
    }
}
