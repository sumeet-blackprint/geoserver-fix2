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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import org.geotools.api.data.Query;
import org.geotools.api.data.SimpleFeatureSource;
import org.geotools.api.filter.FilterFactory;
import org.geotools.data.simple.SimpleFeatureCollection;
import org.geotools.factory.CommonFactoryFinder;
import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Integration tests for URI-template path injection: one published type, query-time path resolution, and ignoring
 * {@code _manifest.json} sidecars.
 */
public class GeoParquetUriTemplateStoreTest {

    private static final FilterFactory FF = CommonFactoryFinder.getFilterFactory();

    @ClassRule
    public static final GeoParquetTestSupport support = new GeoParquetTestSupport();

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private GeoparquetDataStore store;
    private File hiveRoot;

    @Before
    public void setUp() throws IOException {
        hiveRoot = folder.newFolder("site_score");
        // user_id=9001/profile_id=1/cve_ent=31/cve_mun=010/part.parquet
        File partDir = new File(hiveRoot, "user_id=9001/profile_id=1/cve_ent=31/cve_mun=010");
        assertTrue(partDir.mkdirs());
        File src = support.getWorldgridFile("points.parquet");
        Files.copy(src.toPath(), new File(partDir, "part.parquet").toPath());

        // Second user partition
        File partDir2 = new File(hiveRoot, "user_id=9002/profile_id=1/cve_ent=31/cve_mun=010");
        assertTrue(partDir2.mkdirs());
        Files.copy(src.toPath(), new File(partDir2, "part.parquet").toPath());

        // Manifest next to profile — must never be opened as parquet
        File profileDir = new File(hiveRoot, "user_id=9001/profile_id=1");
        Files.writeString(new File(profileDir, "_manifest.json").toPath(), "{\"ok\":true}", StandardCharsets.UTF_8);

        Map<String, Object> params = new HashMap<>();
        params.put(GeoParquetDataStoreFactory.DBTYPE.key, "geoparquet");
        String rootUri = hiveRoot.toURI().toASCIIString(); // ends with /
        String template =
                rootUri + "user_id={user_id}/profile_id={profile_id}/cve_ent={cve_ent}/cve_mun=*/part.parquet";
        String sample = rootUri + "user_id=9001/profile_id=1/cve_ent=31/cve_mun=*/part.parquet";
        params.put(GeoParquetDataStoreFactory.URI_PARAM.key, template);
        params.put(GeoParquetDataStoreFactory.SAMPLE_URI.key, sample);
        params.put(GeoParquetDataStoreFactory.TYPE_NAME.key, "site_score");

        store = (GeoparquetDataStore) new GeoParquetDataStoreFactory().createDataStore(params);
    }

    @After
    public void tearDown() {
        if (store != null) {
            store.dispose();
        }
    }

    @Test
    public void testSinglePublishedType() throws IOException {
        assertEquals(1, store.getTypeNames().length);
        assertEquals("site_score", store.getTypeNames()[0]);
        assertTrue(store.getSQLDialect().isUriTemplate());
        // Schema discovery via sample must succeed even with _manifest.json present
        assertTrue(store.getSchema("site_score").getAttributeCount() > 0);
    }

    @Test
    public void testPathInjectionQuery() throws IOException {
        SimpleFeatureSource source = store.getFeatureSource("site_score");
        Query query = new Query(
                "site_score",
                FF.and(
                        FF.equals(FF.property("user_id"), FF.literal("9001")),
                        FF.and(
                                FF.equals(FF.property("profile_id"), FF.literal("1")),
                                FF.equals(FF.property("cve_ent"), FF.literal("31")))));
        SimpleFeatureCollection features = source.getFeatures(query);
        assertTrue(features.size() > 0);
    }

    @Test
    public void testDifferentUser() throws IOException {
        SimpleFeatureSource source = store.getFeatureSource("site_score");
        Query query = new Query(
                "site_score",
                FF.and(
                        FF.equals(FF.property("user_id"), FF.literal("9002")),
                        FF.and(
                                FF.equals(FF.property("profile_id"), FF.literal("1")),
                                FF.equals(FF.property("cve_ent"), FF.literal("31")))));
        assertTrue(source.getFeatures(query).size() > 0);
    }

    @Test
    public void testMissingFilterRejected() throws IOException {
        SimpleFeatureSource source = store.getFeatureSource("site_score");
        assertThrows(IOException.class, source::getFeatures);
        assertThrows(
                IOException.class, () -> source.getFeatures(FF.equals(FF.property("user_id"), FF.literal("9001"))));
    }

    @Test
    public void testConfigRequiresSampleUri() {
        Map<String, Object> params = new HashMap<>();
        params.put(GeoParquetDataStoreFactory.DBTYPE.key, "geoparquet");
        params.put(GeoParquetDataStoreFactory.URI_PARAM.key, "file:///tmp/user_id={user_id}/part.parquet");
        assertThrows(IOException.class, () -> new GeoParquetDataStoreFactory().createDataStore(params));
    }
}
