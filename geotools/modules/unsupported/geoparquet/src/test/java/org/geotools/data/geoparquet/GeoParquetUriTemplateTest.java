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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import org.geotools.api.filter.Filter;
import org.geotools.api.filter.FilterFactory;
import org.geotools.factory.CommonFactoryFinder;
import org.geotools.util.factory.Hints;
import org.junit.Test;

/** Unit tests for {@link GeoParquetUriTemplate}. */
public class GeoParquetUriTemplateTest {

    private static final FilterFactory FF = CommonFactoryFinder.getFilterFactory();

    private static final String TEMPLATE =
            "file:///mnt/data/user_id={user_id}/profile_id={profile_id}/cve_ent={cve_ent}/cve_mun=*/part.parquet";

    @Test
    public void testIsTemplate() {
        assertTrue(GeoParquetUriTemplate.isTemplate(TEMPLATE));
        assertFalse(GeoParquetUriTemplate.isTemplate("file:///mnt/data/part.parquet"));
        assertFalse(GeoParquetUriTemplate.isTemplate(null));
    }

    @Test
    public void testPlaceholderNames() {
        assertEquals(Set.of("user_id", "profile_id", "cve_ent"), GeoParquetUriTemplate.placeholderNames(TEMPLATE));
    }

    @Test
    public void testToDuckDbPath() {
        assertEquals(
                "/mnt/data/user_id={user_id}/part.parquet",
                GeoParquetUriTemplate.toDuckDbPath("file:///mnt/data/user_id={user_id}/part.parquet"));
        assertEquals("/tmp/x.parquet", GeoParquetUriTemplate.toDuckDbPath("file:/tmp/x.parquet"));
        assertEquals("s3://bucket/x.parquet", GeoParquetUriTemplate.toDuckDbPath("s3://bucket/x.parquet"));
    }

    @Test
    public void testResolveAndSanitize() throws IOException {
        Map<String, String> values = GeoParquetUriTemplate.buildValues(
                TEMPLATE, Map.of("user_id", "9001", "profile_id", "1", "cve_ent", "31"), 0);
        String resolved = GeoParquetUriTemplate.resolve(TEMPLATE, values);
        assertEquals("file:///mnt/data/user_id=9001/profile_id=1/cve_ent=31/cve_mun=*/part.parquet", resolved);
    }

    @Test
    public void testCveEntPadding() throws IOException {
        Map<String, String> values = GeoParquetUriTemplate.buildValues(
                TEMPLATE, Map.of("user_id", "9001", "profile_id", "1", "cve_ent", "31"), 3);
        assertEquals("031", values.get("cve_ent"));
    }

    @Test
    public void testRejectsNonNumeric() {
        assertThrows(IOException.class, () -> GeoParquetUriTemplate.sanitizeValue("user_id", "../etc", null));
        assertThrows(IOException.class, () -> GeoParquetUriTemplate.sanitizeValue("user_id", "9001;drop", null));
    }

    @Test
    public void testExtractFromFilterAndViewparams() {
        Filter filter = FF.and(
                FF.equals(FF.property("user_id"), FF.literal(9001)),
                FF.equals(FF.property("profile_id"), FF.literal("1")));
        Hints hints = new Hints(Hints.VIRTUAL_TABLE_PARAMETERS, Map.of("cve_ent", "31"));
        Map<String, String> raw = GeoParquetUriTemplate.extractRawValues(filter, hints);
        assertEquals("9001", raw.get("user_id"));
        assertEquals("1", raw.get("profile_id"));
        assertEquals("31", raw.get("cve_ent"));
    }

    @Test
    public void testMissingPlaceholderFails() {
        assertThrows(
                IOException.class,
                () -> GeoParquetUriTemplate.buildValues(TEMPLATE, Map.of("user_id", "9001", "profile_id", "1"), null));
    }
}
