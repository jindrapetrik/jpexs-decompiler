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
package com.jpexs.decompiler.flash.importers;

import java.io.File;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Tag importer.
 *
 * @author JPEXS
 */
public class TagImporter {

    static Comparator<File> byExtensionPriority(List<String> extensions) {
        return Comparator.comparingInt((File file) -> {
            String name = file.getName();
            String extension = name.substring(name.lastIndexOf(".") + 1);
            return extensions.indexOf(extension.toLowerCase(Locale.ROOT));
        }).thenComparing(File::getName);
    }
}
