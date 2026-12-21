"""Builds app/src/main/assets/places.bin.gzip, the offline list of world places Gallery uses to name
the place a photo was taken.

The file must not end in ".gz": the Android Gradle plugin unzips such assets and drops the
extension when building the APK, so the app could not find it.

Data: GeoNames (https://www.geonames.org), CC BY 4.0. cities1000 lists every populated place with
at least 1,000 people; admin1CodesASCII gives the state/province names.

Run from anywhere:  python scripts/places.py

Format (big-endian, gzip-compressed), read by PlaceIndex.read():
  4 bytes 'GPLC', int version 1
  int regionCount, then per region: str countryCode, str regionName
  int placeCount,  then per place:  int lat*1e5, int lon*1e5, int population, short regionIndex, str name
  where str is an unsigned short byte length followed by UTF-8 bytes.
"""

import gzip
import io
import struct
import urllib.request
import zipfile
from pathlib import Path

BASE = "https://download.geonames.org/export/dump/"
OUT = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets" / "places.bin.gzip"

# Parts of a city, and places that no longer exist, would split one town into many "places".
SKIPPED_FEATURES = {"PPLX", "PPLH", "PPLQ", "PPLW", "PPLCH"}


def fetch(name: str) -> bytes:
    with urllib.request.urlopen(BASE + name) as response:
        return response.read()


def text(value: str) -> bytes:
    data = value.encode("utf-8")
    return struct.pack(">H", len(data)) + data


def main() -> None:
    region_names = {}
    for line in fetch("admin1CodesASCII.txt").decode("utf-8").splitlines():
        parts = line.split("\t")
        if len(parts) >= 2:
            region_names[parts[0]] = parts[1]

    with zipfile.ZipFile(io.BytesIO(fetch("cities1000.zip"))) as archive:
        rows = archive.read("cities1000.txt").decode("utf-8").splitlines()

    regions: dict[tuple[str, str], int] = {}
    places = []
    for line in rows:
        f = line.split("\t")
        if f[7] in SKIPPED_FEATURES:
            continue
        country = f[8]
        region = region_names.get(f"{country}.{f[10]}", "")
        key = (country, region)
        if key not in regions:
            regions[key] = len(regions)
        places.append((round(float(f[4]) * 1e5), round(float(f[5]) * 1e5), int(f[14] or 0), regions[key], f[1]))

    out = io.BytesIO()
    out.write(b"GPLC" + struct.pack(">i", 1))
    out.write(struct.pack(">i", len(regions)))
    for country, region in regions:
        out.write(text(country) + text(region))
    out.write(struct.pack(">i", len(places)))
    for lat, lon, population, region, name in places:
        out.write(struct.pack(">iiiH", lat, lon, population, region) + text(name))

    OUT.parent.mkdir(parents=True, exist_ok=True)
    # mtime=0 keeps the file byte-for-byte the same when the data hasn't changed.
    OUT.write_bytes(gzip.compress(out.getvalue(), compresslevel=9, mtime=0))
    print(f"{len(places)} places in {len(regions)} regions -> {OUT} ({OUT.stat().st_size // 1024} KB)")


if __name__ == "__main__":
    main()
