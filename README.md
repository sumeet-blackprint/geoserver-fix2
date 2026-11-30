# geoserver-fix2

GeoParquet store URIs can use `{placeholders}` that are filled per request from `CQL_FILTER` or viewparams. A sample URI supplies the schema when the store URI is a template.

## What is on GitHub

This repository has the changed files only (19 files):

- `geotools/modules/unsupported/geoparquet/` — URI template resolution, path injection, and tests
- `geoserver/src/community/geoparquet/` — store UI, labels, and docs for the template parameters
- `wms-proxy.py` and `wms-speed-test-site-score.html` — local page and proxy used to call GeoServer without CORS

The full GeoServer and GeoTools trees, `geoserver-3.0.1-build/`, `local-gs/`, `dist/`, `.tools/`, and `testdata/` stay on the machine that built them. Maven cannot build this GitHub tree by itself. Copy the files above onto full GeoTools 35.1 and GeoServer checkouts, then use the commands below. Java 17 and Maven are required.

## Build

From the directory that contains the full `geotools/` and `geoserver/` checkouts:

```bash
cd geotools
mvn clean install -DskipTests -pl modules/unsupported/geoparquet -am

cd ../geoserver/src
mvn clean install -DskipTests -pl community/geoparquet -am
```

The GeoTools command installs `gt-geoparquet` and the modules it depends on. The GeoServer command builds the `gs-geoparquet` community module against that install. Jars land in each module's `target/` directory.

Run the URI-template tests:

```bash
cd geotools
mvn test -pl modules/unsupported/geoparquet -Dtest=GeoParquetUriTemplateTest,GeoParquetUriTemplateStoreTest
```

## Run

Local WMS test page. `wms-proxy.py` serves the HTML and forwards `/geoserver/` to the upstream in that file (`http://34.26.116.123:8081`):

```bash
python3 wms-proxy.py
```

Open http://127.0.0.1:8765/wms-speed-test-site-score.html

Local GeoServer binary in this workspace (not in the GitHub repo):

```bash
local-gs/bin/startup.sh
```

Stop it with `local-gs/bin/shutdown.sh`. Copy the built `gs-geoparquet` and `gt-geoparquet` jars into `local-gs/webapps/geoserver/WEB-INF/lib/` before startup when you want that binary to pick up a new build.
