/*
 *    GeoTools - The Open Source Java GIS Toolkit
 *    http://geotools.org
 *
 *    (C) 2002-2026, Open Source Geospatial Foundation (OSGeo)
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

import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.AWS_PROFILE;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.AWS_REGION;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.CVE_ENT_PAD;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.ENDPOINT;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.MAX_HIVE_DEPTH;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.SAMPLE_URI;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.TYPE_NAME;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.URI_PARAM;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.URL_STYLE;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.USE_AWS_CREDENTIAL_CHAIN;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Map;
import java.util.Objects;

/**
 * Configuration class for GeoParquet DataStore.
 *
 * <p>Supports both concrete URIs and URI templates with <code>{placeholder}</code> segments. When a template is used,
 * {@code sample_uri} is required so store creation can derive schema without listing the entire Hive tree.
 */
class GeoParquetConfig {

    private final String uriString;
    private final String sampleUriString;
    private final String typeName;
    private final Integer maxHiveDepth;
    private final Integer cveEntPad;
    private final boolean useAwsCredentialChain;
    private final String awsRegion;
    private final String awsProfile;
    private final String endpoint;
    private final String urlStyle;

    public GeoParquetConfig(
            String uriString,
            String sampleUriString,
            String typeName,
            Integer maxHiveDepth,
            Integer cveEntPad,
            boolean useAwsCredentialChain,
            String awsRegion,
            String awsProfile,
            String endpoint,
            String urlStyle) {
        this.uriString = Objects.requireNonNull(uriString, "uri");
        this.sampleUriString = sampleUriString;
        this.typeName = typeName;
        this.maxHiveDepth = maxHiveDepth;
        this.cveEntPad = cveEntPad;
        this.useAwsCredentialChain = useAwsCredentialChain;
        this.awsRegion = awsRegion;
        this.awsProfile = awsProfile;
        this.endpoint = endpoint;
        this.urlStyle = urlStyle;
    }

    public static GeoParquetConfig valueOf(Map<String, ?> params) throws IOException {
        String uri = Objects.requireNonNull((String) URI_PARAM.lookUp(params), "uri is required");
        String sampleUri = (String) SAMPLE_URI.lookUp(params);
        String typeName = (String) TYPE_NAME.lookUp(params);
        Integer maxHiveDepth = (Integer) MAX_HIVE_DEPTH.lookUp(params);
        if (maxHiveDepth != null && maxHiveDepth < 0) {
            throw new IOException(MAX_HIVE_DEPTH.key + " is negative: " + maxHiveDepth);
        }
        Integer cveEntPad = (Integer) CVE_ENT_PAD.lookUp(params);
        if (cveEntPad != null && cveEntPad < 0) {
            throw new IOException(CVE_ENT_PAD.key + " is negative: " + cveEntPad);
        }

        if (GeoParquetUriTemplate.isTemplate(uri)) {
            if (sampleUri == null || sampleUri.isBlank()) {
                throw new IOException(
                        "URI contains {placeholders}; '" + SAMPLE_URI.key + "' is required for schema discovery");
            }
            if (GeoParquetUriTemplate.isTemplate(sampleUri)) {
                throw new IOException("'" + SAMPLE_URI.key + "' must be a concrete URI without placeholders");
            }
            if (typeName == null || typeName.isBlank()) {
                typeName = "geoparquet";
            }
        } else {
            // Validate concrete URI parses
            try {
                new URI(uri);
            } catch (URISyntaxException e) {
                throw new IOException("Invalid uri: " + uri, e);
            }
        }

        Boolean useAwsCredentialChain = (Boolean) USE_AWS_CREDENTIAL_CHAIN.lookUp(params);
        if (useAwsCredentialChain == null) {
            useAwsCredentialChain = false;
        }
        String awsRegion = (String) AWS_REGION.lookUp(params);
        String awsProfile = (String) AWS_PROFILE.lookUp(params);
        String endpoint = (String) ENDPOINT.lookUp(params);
        String urlStyle = (String) URL_STYLE.lookUp(params);
        return new GeoParquetConfig(
                uri,
                sampleUri,
                typeName,
                maxHiveDepth,
                cveEntPad,
                useAwsCredentialChain,
                awsRegion,
                awsProfile,
                endpoint,
                urlStyle);
    }

    /** Raw store URI (may contain <code>{placeholders}</code>). */
    public String getUriString() {
        return uriString;
    }

    /** Whether the store URI is a template requiring per-request path injection. */
    public boolean isUriTemplate() {
        return GeoParquetUriTemplate.isTemplate(uriString);
    }

    /**
     * Concrete URI used only for schema / store-create discovery when {@link #isUriTemplate()} is true.
     *
     * @return sample URI, or null when not in template mode
     */
    public String getSampleUriString() {
        return sampleUriString;
    }

    /**
     * Published feature type name for template mode (defaults to {@code geoparquet}).
     *
     * @return configured type name, or null in non-template mode (names come from hive partitions)
     */
    public String getTypeName() {
        return typeName;
    }

    /**
     * Gets the target URI for non-template GeoParquet data sources.
     *
     * @return The target URI
     * @throws IllegalStateException if the configured URI is a template
     */
    public URI getTargetUri() {
        if (isUriTemplate()) {
            throw new IllegalStateException("URI is a template; use getUriString()/getSampleUriString() instead");
        }
        try {
            return new URI(uriString);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    public Integer getMaxHiveDepth() {
        return maxHiveDepth;
    }

    /** Zero-pad width for {@code cve_ent} path segments; null or 0 means no padding. */
    public Integer getCveEntPad() {
        return cveEntPad;
    }

    public boolean isUseAwsCredentialChain() {
        return useAwsCredentialChain;
    }

    public String getAwsRegion() {
        return awsRegion;
    }

    public String getAwsProfile() {
        return awsProfile;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getUrlStyle() {
        return urlStyle;
    }
}
