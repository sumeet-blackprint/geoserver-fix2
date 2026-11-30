/* (c) 2025 Open Source Geospatial Foundation - all rights reserved
 * This code is licensed under the GPL 2.0 license, available at the root
 * application directory.
 */
package org.geoserver.web.data.store.geoparquet;

import static org.geoserver.web.util.WebUtils.IsWicketCssFileEmpty;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.AWS_PROFILE;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.AWS_REGION;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.CVE_ENT_PAD;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.ENDPOINT;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.MAX_HIVE_DEPTH;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.MEMORY_LIMIT;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.SAMPLE_URI;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.THREADS;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.TYPE_NAME;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.URI_PARAM;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.URL_STYLE;
import static org.geotools.data.geoparquet.GeoParquetDataStoreFactory.USE_AWS_CREDENTIAL_CHAIN;

import java.util.Map;
import org.apache.wicket.Component;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.panel.Panel;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.PropertyModel;
import org.geoserver.catalog.DataStoreInfo;
import org.geoserver.web.data.store.StoreEditPanel;
import org.geoserver.web.data.store.panel.CheckBoxParamPanel;
import org.geoserver.web.data.store.panel.TextParamPanel;
import org.geoserver.web.util.MapModel;
import org.geoserver.web.wicket.ParamResourceModel;
import org.geoserver.web.wicket.form.ConverterModel;
import org.geoserver.web.wicket.form.NumberParamPanel;
import org.geotools.api.data.DataAccessFactory.Param;

/**
 * Specific edit panel for GeoParquet data stores.
 *
 * <p>This panel provides a user interface for configuring GeoParquet datastores in the GeoServer admin UI. It extends
 * {@link StoreEditPanel} to create a form with fields specific to the GeoParquet format's connection parameters.
 *
 * <p>The panel includes configuration for:
 *
 * <ul>
 *   <li>URI input with support for local files, mounted cloud buckets ({@code file://}), HTTP/HTTPS, S3, globs, and
 *       URI templates with placeholders
 *   <li>Sample URI and type name for template-mode schema discovery (e.g. private GCS mounted via gcsfuse)
 *   <li>Hive partitioning depth control for partitioned datasets
 *   <li>AWS credential chain authentication for secure S3 access (not used for mounted {@code file://} GCS)
 *   <li>AWS region override for S3 connections
 *   <li>AWS profile selection for credential management
 * </ul>
 *
 * @see org.geotools.data.geoparquet.GeoParquetDataStoreFactory
 */
@SuppressWarnings("serial")
public class GeoParquetDataStoreEditPanel extends StoreEditPanel {

    private static final boolean isCssEmpty = IsWicketCssFileEmpty(GeoParquetDataStoreEditPanel.class);

    @Override
    public void renderHead(org.apache.wicket.markup.head.IHeaderResponse response) {
        super.renderHead(response);
        // if the panel-specific CSS file contains actual css then have the browser load the css
        if (!isCssEmpty) {
            response.render(org.apache.wicket.markup.head.CssHeaderItem.forReference(
                    new org.apache.wicket.request.resource.PackageResourceReference(
                            getClass(), getClass().getSimpleName() + ".css")));
        }
    }

    /**
     * Creates a new GeoParquet-specific parameters panel with a list of input fields matching the {@link Param}s for
     * the factory.
     *
     * @param componentId the id for this component instance
     * @param storeEditForm the form being built by the calling class, whose model is the {@link DataStoreInfo} being
     *     edited
     */
    public GeoParquetDataStoreEditPanel(
            final String componentId, @SuppressWarnings("rawtypes") final Form storeEditForm) {
        super(componentId, storeEditForm);

        @SuppressWarnings("unchecked")
        final IModel<DataStoreInfo> model = storeEditForm.getModel();
        setDefaultModel(model);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Initialize the components at this stage instead of the constructor to avoid these warnings in the logs:
     * {@code [wicket.Localizer] - Tried to retrieve a localized string for a component that has not yet been added to
     * the page. This can sometimes lead to an invalid or no localized resource returned. Make sure you are not calling
     * Component#getString() inside your Component's constructor. Offending component: [GeoParquetDataStoreEditPanel
     * [Component id = parametersPanel]] - Resource key: uri }
     */
    @Override
    protected void onInitialize() {
        super.onInitialize();

        @SuppressWarnings("unchecked")
        final IModel<DataStoreInfo> model = storeEditForm.getModel();
        setDefaultModel(model);

        final IModel<Map<String, Object>> paramsModel = new PropertyModel<>(model, "connectionParameters");

        add(buildUriParamPanel(paramsModel));
        add(buildSampleUriParamPanel(paramsModel));
        add(buildTypeNamePanel(paramsModel));
        add(buildCveEntPadPanel(paramsModel));
        add(buildMaxHiveDepth(paramsModel));
        add(buildUseAwsCredentialChain(paramsModel));
        add(buildAwsRegion(paramsModel));
        add(buildAwsProfile(paramsModel));
        add(buildS3Endpoint(paramsModel));
        add(buildUrlStyle(paramsModel));
        add(buildDuckDBMemoryLimit(paramsModel));
        add(buildDuckDBMaxThreads(paramsModel));
    }

    /**
     * Creates a number field panel for configuring the maximum depth of Hive partitioning.
     *
     * <p>Hive partitioning is a technique used to organize data in a hierarchical folder structure where each level
     * represents a partition dimension (e.g., year=2023/month=01/day=15). This parameter controls how deep the
     * partitioning structure should be traversed.
     *
     * <p>The panel is configured to:
     *
     * <ul>
     *   <li>Accept only integer values
     *   <li>Have a minimum value of 0 (no partitioning)
     *   <li>Use an increment step of 1
     *   <li>Be required or optional based on the factory's parameter definition
     * </ul>
     *
     * <p>A {@link ConverterModel} is used to ensure proper type conversion, since the connection parameter might be
     * stored as a String but needs to be used as an Integer in the UI. This is particularly important when editing
     * existing datastores where the parameter may have been stored with a different type than expected.
     *
     * @param paramsModel The model containing all datastore connection parameters
     * @return A configured {@link NumberParamPanel} for the max_hive_depth parameter
     */
    private NumberParamPanel<Integer> buildMaxHiveDepth(final IModel<Map<String, Object>> paramsModel) {
        return buildNumberParamPanel(MAX_HIVE_DEPTH, paramsModel, 0, 1);
    }

    private NumberParamPanel<Integer> buildNumberParamPanel(
            Param param, IModel<Map<String, Object>> paramsModel, int minimum, int step) {
        String key = param.key;
        boolean required = param.required;

        // Use ConverterModel to ensure proper conversion from String to Integer
        // This handles cases where the max_hive_depth might be stored as a String
        // but needs to be presented and handled as an Integer in the UI
        IModel<Object> rawModel = new MapModel<>(paramsModel, key);
        IModel<Integer> model = new ConverterModel<>(rawModel, Integer.class);

        ParamResourceModel resourceModel = new ParamResourceModel(key, this);

        return new NumberParamPanel<>(key, model, resourceModel, Integer.class)
                .setRequired(required)
                .setMinimum(minimum)
                .setStep(step);
    }

    /**
     * Creates a text field for the GeoParquet URI.
     *
     * <p>Uses a plain text field (not URIParamPanel) so URI templates with placeholders are accepted. Java's
     * java.net.URI rejects unescaped braces, which would block path-injection templates.
     */
    protected Panel buildUriParamPanel(final IModel<Map<String, Object>> paramsModel) {
        return buildTextParamPanel(URI_PARAM, paramsModel);
    }

    /**
     * Concrete sample URI used only for schema discovery when uri is a template.
     *
     * <p>Uses a plain text field (same as the template URI) so globs are accepted without strict java.net.URI
     * validation. Existence is checked when the store is created/opened by GeoTools, not by the Wicket form.
     */
    protected Panel buildSampleUriParamPanel(final IModel<Map<String, Object>> paramsModel) {
        return buildTextParamPanel(SAMPLE_URI, paramsModel);
    }

    private TextParamPanel<String> buildTypeNamePanel(final IModel<Map<String, Object>> paramsModel) {
        return buildTextParamPanel(TYPE_NAME, paramsModel);
    }

    private NumberParamPanel<Integer> buildCveEntPadPanel(final IModel<Map<String, Object>> paramsModel) {
        return buildNumberParamPanel(CVE_ENT_PAD, paramsModel, 0, 1);
    }

    /**
     * Creates a checkbox panel for enabling AWS credential chain authentication.
     *
     * <p>When enabled, the datastore will use AWS SDK's credential chain to automatically discover credentials from
     * multiple sources in order of precedence:
     *
     * <ul>
     *   <li>Environment variables (AWS_ACCESS_KEY_ID, AWS_SECRET_ACCESS_KEY)
     *   <li>AWS configuration files (~/.aws/credentials, ~/.aws/config)
     *   <li>IAM instance profiles (for EC2 instances)
     *   <li>ECS task roles (for containerized applications)
     *   <li>AWS SSO sessions and federation
     * </ul>
     *
     * <p>This is the recommended and secure approach for S3 authentication, replacing the deprecated practice of
     * embedding credentials in the URI query string.
     *
     * @param paramsModel The model containing all datastore connection parameters
     * @return A configured {@link CheckBoxParamPanel} for the use_aws_credential_chain parameter
     */
    private CheckBoxParamPanel buildUseAwsCredentialChain(final IModel<Map<String, Object>> paramsModel) {
        String key = USE_AWS_CREDENTIAL_CHAIN.key;
        IModel<Boolean> model = new MapModel<>(paramsModel, key);
        ParamResourceModel resourceModel = new ParamResourceModel(key, this);
        return new CheckBoxParamPanel(key, model, resourceModel);
    }

    /**
     * Creates a text field panel for specifying the AWS region for S3 access.
     *
     * <p>This parameter allows overriding the AWS region when using credential chain authentication. If not specified,
     * the region will be determined automatically from:
     *
     * <ul>
     *   <li>AWS_DEFAULT_REGION environment variable
     *   <li>Region configuration in ~/.aws/config
     *   <li>Instance metadata (for EC2 instances)
     * </ul>
     *
     * <p>Common values include:
     *
     * <ul>
     *   <li>us-east-1 (US East, N. Virginia)
     *   <li>us-west-2 (US West, Oregon)
     *   <li>eu-west-1 (Europe, Ireland)
     *   <li>ap-southeast-1 (Asia Pacific, Singapore)
     * </ul>
     *
     * @param paramsModel The model containing all datastore connection parameters
     * @return A configured {@link TextParamPanel} for the aws_region parameter
     */
    private TextParamPanel<String> buildAwsRegion(final IModel<Map<String, Object>> paramsModel) {
        return buildTextParamPanel(AWS_REGION, paramsModel);
    }

    /**
     * Creates a text field panel for specifying an AWS profile name.
     *
     * <p>This parameter allows loading credentials from a specific named profile in AWS configuration files
     * (~/.aws/credentials and ~/.aws/config). If not specified, the default profile or the profile set via the
     * AWS_PROFILE environment variable will be used.
     *
     * <p>AWS profiles allow maintaining separate credential sets for different:
     *
     * <ul>
     *   <li>AWS accounts
     *   <li>Environments (development, staging, production)
     *   <li>Roles and permissions
     *   <li>Regions
     * </ul>
     *
     * <p>This parameter requires use_aws_credential_chain to be enabled.
     *
     * @param paramsModel The model containing all datastore connection parameters
     * @return A configured {@link TextParamPanel} for the aws_profile parameter
     */
    private TextParamPanel<String> buildAwsProfile(final IModel<Map<String, Object>> paramsModel) {
        return buildTextParamPanel(AWS_PROFILE, paramsModel);
    }

    private TextParamPanel<String> buildS3Endpoint(final IModel<Map<String, Object>> paramsModel) {
        return buildTextParamPanel(ENDPOINT, paramsModel);
    }

    private Component buildUrlStyle(IModel<Map<String, Object>> paramsModel) {
        return buildTextParamPanel(URL_STYLE, paramsModel);
    }

    private Component buildDuckDBMemoryLimit(IModel<Map<String, Object>> paramsModel) {
        return buildTextParamPanel(MEMORY_LIMIT, paramsModel);
    }

    private Component buildDuckDBMaxThreads(IModel<Map<String, Object>> paramsModel) {
        return buildNumberParamPanel(THREADS, paramsModel, 0, 1);
    }

    private TextParamPanel<String> buildTextParamPanel(Param param, IModel<Map<String, Object>> paramsModel) {
        String key = param.key;
        boolean required = param.required;
        IModel<String> model = new MapModel<>(paramsModel, key);
        ParamResourceModel resourceModel = new ParamResourceModel(key, this);
        return new TextParamPanel<>(key, model, resourceModel, required);
    }
}
