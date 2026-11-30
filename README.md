# geoserver-fix2

Snapshot of the local GeoParquet URI-template work. This repository is not the full GeoServer or GeoTools source trees.

GeoParquet store URIs can use `{placeholders}` that are filled per request from `CQL_FILTER` or viewparams. A sample URI supplies the schema when the store URI is a template.

Included paths:

- `geotools/modules/unsupported/geoparquet/` — URI template resolution, path injection, and tests
- `geoserver/src/community/geoparquet/` — store UI, labels, and docs for the template parameters
- `wms-proxy.py` and `wms-speed-test-site-score.html` — local page and proxy used to call GeoServer without CORS
