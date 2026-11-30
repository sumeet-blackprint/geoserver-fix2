# GeoParquet Extension for GeoServer

This extension adds support for the GeoParquet format to GeoServer. GeoParquet is an open format for geospatial data that builds on Apache Parquet, providing efficient columnar storage for geospatial data.

## GeoParquet DataStore

The extension includes a custom DataStore implementation that allows GeoServer to read from:

- Local GeoParquet files (file://)
- Mounted cloud buckets (GCS/S3 via gcsfuse / s3fs, still as file://)
- Remote GeoParquet files via HTTP/HTTPS (http://, https://)
- S3-hosted GeoParquet files (s3://) with AWS credential chain
- Directories containing multiple GeoParquet files
- Hive-partitioned datasets with key=value directory structures
- URI templates with `{placeholders}` resolved per request from CQL / viewparams

## Private GCS bucket on a VM that already has access

DuckDB/GeoParquet does not inherit a GCE service account for `gs://` the way AWS instance roles work for `s3://`.
If the GeoServer VM already has access to a private GCS bucket, mount the bucket and point the store at `file://`:

```bash
# on the GeoServer VM (service account must have roles/storage.objectViewer)
sudo mkdir -p /mnt/gcs-data
sudo gcsfuse --implicit-dirs YOUR_BUCKET_NAME /mnt/gcs-data
# verify
ls /mnt/gcs-data
```

Then in GeoServer UI use `file:///mnt/gcs-data/...` (leave **Use AWS Credential Chain** unchecked).

### GeoServer UI (Stores → Add New Store → GeoParquet)

| Field | Example | Notes |
| --- | --- | --- |
| **GeoParquet URI** | `file:///mnt/gcs-data/user_id={user_id}/profile_id={profile_id}/cve_ent={cve_ent}/cve_mun=*/part.parquet` | Template; placeholders filled from WMS/WFS `CQL_FILTER` or viewparams |
| **Sample URI** | `file:///mnt/gcs-data/user_id=9001/profile_id=1/cve_ent=31/cve_mun=*/part.parquet` | Required for templates; one real subtree for schema only |
| **Feature type name** | `geoparquet` | Optional; default `geoparquet` |
| **cve_ent zero-pad width** | `2` or `0` | Match on-disk folder names (`31` vs `031`) |
| **Use AWS Credential Chain** | unchecked | Not used for mounted GCS |
| AWS Region / Profile / Endpoint | leave empty | S3 only |

Publish the layer, then request with partition keys, e.g.:

```
CQL_FILTER=user_id=9001 AND profile_id=1 AND cve_ent=31
```

or viewparams such as `user_id:9001;profile_id:1;cve_ent:31`.

## Web UI Components

The extension provides a customized user interface for configuring GeoParquet data stores in the GeoServer web admin interface, with:

- Specialized form fields for GeoParquet-specific parameters
- Logical ordering of configuration parameters (URI first, required fields next)
- Visual cues for required parameters
- Helpful tooltips and descriptions

## Configuration Parameters

The GeoParquet DataStore supports the following key parameters:

- **uri**: Path to a GeoParquet file or directory (required)
    - Local / mounted: `file:///path/to/data.parquet` or `file:///mnt/gcs-data/...`
    - Template: `file:///mnt/gcs-data/user_id={user_id}/.../part.parquet`
    - HTTP: `https://example.com/data.parquet`
    - S3: `s3://bucket/path/to/data.parquet` (use AWS credential chain, or query-string keys)

- **sample_uri**: Concrete URI used only for schema discovery when **uri** is a template (required in that case)

- **type_name**: Published feature type name in template mode (default: `geoparquet`)

- **cve_ent_pad**: Zero-pad width for `cve_ent` path segments in templates (optional)

- **max_hive_depth**: Maximum depth of Hive partition hierarchy to use (optional)
    - Null (default): Use all partition levels
    - 0: Group all files together
    - 1+: Use specific level of partitioning

- **use_aws_credential_chain**: Use the AWS SDK credential chain for S3 authentication (default: false). Leave off for `file://` mounted GCS.

- **aws_region**: AWS region for S3 access (optional)

- **aws_profile**: AWS profile name to load credentials from `~/.aws/credentials` (optional)

- **endpoint**: S3 endpoint for S3-compatible services such as MinIO or Ceph (optional)

- **url_style**: S3 URL style, such as `path` for path-style access to S3-compatible services (optional)

- **memory_limit**: DuckDB memory limit for the store, for example `1GB` (optional)

- **threads**: DuckDB maximum number of execution threads for the store. Must be greater than zero when provided (optional)

- **simplification**: Enable geometry simplification for rendering optimization (default: true)

- **namespace**: Custom namespace URI for features (optional)

## Example REST requests
A few example requests for uploading and retrieving data.

To upload file to the data store:
```
curl --request PUT \
  --url <base_url>/rest/workspaces/tiger/datastores/test/file.geoparquet \
  --header 'Authorization: Basic ' \
  --header 'Content-Type: application/octet-stream' \
  --data '<file_content>'
```

To retrieve files for the data store as a zip file with MIME type application/zip:
```
curl --request GET \
--url <base_url>/rest/workspaces/tiger/datastores/test/file.geoparquet \
--header 'Authorization: Basic ' \
```

## Adding a GeoParquet Layer

To add a GeoParquet layer in GeoServer:

1. Go to "Stores" > "Add New Store"
2. Select "GeoParquet"
3. Configure the connection parameters
4. Click "Save"
5. Publish layers from the new datastore
