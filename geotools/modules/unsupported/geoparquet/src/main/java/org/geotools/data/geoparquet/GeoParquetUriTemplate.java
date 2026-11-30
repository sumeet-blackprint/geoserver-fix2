/*
 *    GeoTools - The Open Source Java GIS Toolkit
 *    http://geotools.org
 *
 *    (C) 2026, Open Source Geospatial Foundation (OSGeo)
 *
 *    This library is free software; you can redistribute it and/or
 *    modify it under the terms of the GNU Lesser General Public
 *    License as published by the Free Software Foundation;
 *    version 2.1 of the License.
 *
 *    This library is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 *    Lesser General Public License for more details.
 */
package org.geotools.data.geoparquet;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.geotools.api.filter.And;
import org.geotools.api.filter.Filter;
import org.geotools.api.filter.Or;
import org.geotools.api.filter.PropertyIsEqualTo;
import org.geotools.api.filter.expression.Expression;
import org.geotools.api.filter.expression.Literal;
import org.geotools.api.filter.expression.PropertyName;
import org.geotools.util.factory.Hints;

/**
 * Helpers for GeoParquet URI templates such as <code>
 * file:///data/user_id={user_id}/profile_id={profile_id}/cve_ent={cve_ent}/cve_mun=*&#47;part.parquet</code>.
 *
 * <p>Placeholders are substituted from CQL/Filter equality predicates and optional viewparams. Values are validated to
 * numeric digits only to prevent path injection.
 */
final class GeoParquetUriTemplate {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_]*)\\}");
    private static final Pattern SAFE_VALUE = Pattern.compile("[0-9]+");

    private GeoParquetUriTemplate() {}

    /** Returns true if the URI contains at least one <code>{name}</code> placeholder. */
    public static boolean isTemplate(String uri) {
        return uri != null && PLACEHOLDER.matcher(uri).find();
    }

    /** Returns placeholder names in the order they appear in the template. */
    public static Set<String> placeholderNames(String uri) {
        if (uri == null) {
            return Set.of();
        }
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = PLACEHOLDER.matcher(uri);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return Collections.unmodifiableSet(names);
    }

    /**
     * Converts a {@code file:} URI (including templates with braces) to a DuckDB filesystem path. Non-file URIs are
     * returned unchanged.
     */
    public static String toDuckDbPath(String uriOrPath) {
        if (uriOrPath == null || !uriOrPath.startsWith("file:")) {
            return uriOrPath;
        }
        String rest = uriOrPath.substring("file:".length());
        if (rest.startsWith("//")) {
            rest = rest.substring(2);
            // file:///mnt/... → /mnt/... ; file://host/path left as host/path
            if (!rest.startsWith("/") && rest.contains("/")) {
                // keep host/path form for rare file://host/... usage
                return rest;
            }
        }
        if (!rest.startsWith("/")) {
            rest = "/" + rest;
        }
        return rest;
    }

    /**
     * Resolves a URI template by substituting placeholder values.
     *
     * @param template URI template with <code>{name}</code> placeholders
     * @param values placeholder name → value map (already validated / padded)
     * @return resolved URI/path string
     * @throws IOException if a required placeholder value is missing
     */
    public static String resolve(String template, Map<String, String> values) throws IOException {
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(values, "values");
        StringBuffer out = new StringBuffer();
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            String name = matcher.group(1);
            String value = values.get(name);
            if (value == null) {
                throw new IOException("Missing required URI template value for '{" + name + "}'");
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /**
     * Validates a partition value and optionally zero-pads {@code cve_ent}.
     *
     * @param name placeholder / attribute name
     * @param rawValue raw filter/viewparam value
     * @param cveEntPad zero-pad width for {@code cve_ent} (0 or null = no padding)
     * @return sanitized value
     * @throws IOException if the value is not digits-only
     */
    public static String sanitizeValue(String name, String rawValue, Integer cveEntPad) throws IOException {
        if (rawValue == null || rawValue.isBlank()) {
            throw new IOException("Empty value for URI template parameter '" + name + "'");
        }
        String value = rawValue.trim();
        if (!SAFE_VALUE.matcher(value).matches()) {
            throw new IOException(
                    "Invalid value for URI template parameter '" + name + "': only digits [0-9]+ are allowed");
        }
        if ("cve_ent".equals(name) && cveEntPad != null && cveEntPad > 0) {
            if (value.length() > cveEntPad) {
                throw new IOException("cve_ent value '" + value + "' exceeds pad width " + cveEntPad);
            }
            return String.format(Locale.ROOT, "%0" + cveEntPad + "d", Long.parseLong(value));
        }
        return value;
    }

    /**
     * Builds a sanitized value map for all placeholders in the template.
     *
     * @throws IOException if any placeholder is missing or invalid
     */
    public static Map<String, String> buildValues(String template, Map<String, String> rawValues, Integer cveEntPad)
            throws IOException {
        Map<String, String> resolved = new LinkedHashMap<>();
        for (String name : placeholderNames(template)) {
            String raw = rawValues.get(name);
            if (raw == null) {
                // case-insensitive fallback
                raw = rawValues.entrySet().stream()
                        .filter(e -> e.getKey() != null && e.getKey().equalsIgnoreCase(name))
                        .map(Map.Entry::getValue)
                        .findFirst()
                        .orElse(null);
            }
            resolved.put(name, sanitizeValue(name, raw, cveEntPad));
        }
        return resolved;
    }

    /**
     * Collects equality values from a GeoTools filter and optional viewparams hint map.
     *
     * <p>Only {@link PropertyIsEqualTo} and {@link And} combinations are considered. {@link Or} is ignored for path
     * injection (path must be unambiguous).
     */
    @SuppressWarnings("unchecked")
    public static Map<String, String> extractRawValues(Filter filter, Hints hints) {
        Map<String, String> values = new LinkedHashMap<>();
        if (hints != null) {
            Object viewParams = hints.get(Hints.VIRTUAL_TABLE_PARAMETERS);
            if (viewParams instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        values.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
                    }
                }
            }
        }
        if (filter != null && filter != Filter.INCLUDE) {
            collectEquals(filter, values);
        }
        return values;
    }

    private static void collectEquals(Filter filter, Map<String, String> values) {
        if (filter instanceof And and) {
            for (Filter child : and.getChildren()) {
                collectEquals(child, values);
            }
            return;
        }
        if (filter instanceof Or) {
            // Ambiguous for path injection — ignore OR branches
            return;
        }
        if (filter instanceof PropertyIsEqualTo equal) {
            Expression e1 = equal.getExpression1();
            Expression e2 = equal.getExpression2();
            putIfPropertyLiteral(e1, e2, values);
            putIfPropertyLiteral(e2, e1, values);
        }
    }

    private static void putIfPropertyLiteral(
            Expression maybeProperty, Expression maybeLiteral, Map<String, String> values) {
        if (maybeProperty instanceof PropertyName property && maybeLiteral instanceof Literal literal) {
            Object value = literal.getValue();
            if (value != null) {
                values.put(property.getPropertyName(), String.valueOf(value));
            }
        }
    }
}
