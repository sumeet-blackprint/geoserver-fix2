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
import java.util.Map;
import org.geotools.api.data.Query;
import org.geotools.api.data.SimpleFeatureSource;
import org.geotools.api.feature.simple.SimpleFeatureType;
import org.geotools.api.feature.type.Name;
import org.geotools.api.filter.Filter;
import org.geotools.data.simple.SimpleFeatureCollection;
import org.geotools.feature.NameImpl;
import org.geotools.util.factory.Hints;

/**
 * Feature source that resolves a GeoParquet URI template from request filters / viewparams before reading features.
 *
 * <p>Each distinct resolved path gets its own cached DuckDB view so concurrent WMS requests for different users do not
 * race on a single shared view definition.
 */
class PathInjectingFeatureSource extends OverridingFeatureSource {

    private final GeoparquetDataStore geoStore;
    private final String publishedTypeName;

    PathInjectingFeatureSource(
            SimpleFeatureSource delegate,
            GeoparquetDataStore geoStore,
            SimpleFeatureType overridingType,
            String publishedTypeName) {
        super(delegate, geoStore, overridingType);
        this.geoStore = geoStore;
        this.publishedTypeName = publishedTypeName;
    }

    @Override
    public SimpleFeatureCollection getFeatures() throws IOException {
        throw new IOException("URI template store requires partition keys in CQL_FILTER or viewparams "
                + "(e.g. user_id, profile_id, cve_ent); refusing full-tree scan");
    }

    @Override
    public SimpleFeatureCollection getFeatures(Filter filter) throws IOException {
        Query query = new Query(publishedTypeName, filter);
        return getFeatures(query);
    }

    @Override
    public SimpleFeatureCollection getFeatures(Query query) throws IOException {
        Filter filter = query.getFilter() != null ? query.getFilter() : Filter.INCLUDE;
        Hints hints = query.getHints();
        Map<String, String> raw = GeoParquetUriTemplate.extractRawValues(filter, hints);
        String dynamicView = geoStore.getSQLDialect().resolveAndEnsureView(raw);

        Query redirected = new Query(query);
        redirected.setTypeName(dynamicView);

        Name dynName = new NameImpl(geoStore.getNamespaceURI(), dynamicView);
        GeoParquetDialect.CURRENT_TYPENAME.set(dynamicView);
        try {
            geoStore.getSQLDialect().ensureViewExists(dynamicView);
            SimpleFeatureSource dynSource = geoStore.getDelegateFeatureSource(dynName);
            return new OverridingFeatureCollection(dynSource.getFeatures(redirected), getSchema());
        } finally {
            GeoParquetDialect.CURRENT_TYPENAME.remove();
        }
    }
}
