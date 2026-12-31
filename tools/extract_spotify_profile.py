#!/usr/bin/env python3
"""Offline static DEX verifier for SpotEnhance ReflectionProfiles.

Scans a local Spotify base.apk without executing target code and fails closed
if any required visual class, method, or field candidate is missing or ambiguous (count != 1).
"""

import hashlib
import json
import struct
import sys
import zipfile
from pathlib import Path


def read_uleb128(data: bytes, offset: int):
    result, shift = 0, 0
    while True:
        b = data[offset]
        offset += 1
        result |= (b & 0x7F) << shift
        if (b & 0x80) == 0:
            return result, offset
        shift += 7


def decode_mutf8(data: bytes, offset: int) -> str:
    _, pos = read_uleb128(data, offset)
    end = data.find(b"\x00", pos)
    return data[pos:end].decode("utf-8", errors="replace")


def inspect_apk(apk_path: Path) -> dict:
    sha256 = hashlib.sha256(apk_path.read_bytes()).hexdigest()
    overlay_fields = []
    track_methods = []
    metadata_methods = []
    found_classes = set()

    required_classes = {
        "Lcom/spotify/mainlayout/ui/view/containers/MainLayoutContentContainerView;",
        "Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;",
        "Lcom/spotify/nowplaying/musicinstallation/NowPlayingActivity;",
        "Lcom/spotify/nowplaying/scroll/view/PeekScrollView;",
        "Lcom/spotify/nowplaying/uiusecases/overlay/OverlayHidingGradientBackgroundView;",
        "Lcom/spotify/betamax/player/VideoSurfaceView;",
        "Lcom/spotify/player/model/AutoValue_PlayerState$Builder;",
        "Lcom/spotify/player/model/PlayerState;",
        "Lcom/spotify/player/model/ContextTrack;",
    }

    with zipfile.ZipFile(apk_path, "r") as zf:
        dex_names = sorted([n for n in zf.namelist() if n.endswith(".dex")], key=lambda x: (len(x), x))
        for dname in dex_names:
            raw = zf.read(dname)
            (
                _, _, _, _, _, _, _, _, _,
                s_sz, s_off, t_sz, t_off, p_sz, p_off,
                f_sz, f_off, m_sz, m_off, c_sz, c_off, _, _
            ) = struct.unpack_from("<8sI20sIIIIIIIIIIIIIIIIIIII", raw, 0)
            strings = [decode_mutf8(raw, struct.unpack_from("<I", raw, s_off + i * 4)[0]) for i in range(s_sz)]
            types = [strings[struct.unpack_from("<I", raw, t_off + i * 4)[0]] for i in range(t_sz)]
            protos = []
            for i in range(p_sz):
                _, ret_idx, params_off = struct.unpack_from("<III", raw, p_off + i * 12)
                params = []
                if params_off:
                    (cnt,) = struct.unpack_from("<I", raw, params_off)
                    params = [types[struct.unpack_from("<H", raw, params_off + 4 + j * 2)[0]] for j in range(cnt)]
                protos.append((types[ret_idx], params))
            fields = [
                (types[c], types[t], strings[n])
                for c, t, n in (struct.unpack_from("<HHI", raw, f_off + i * 8) for i in range(f_sz))
            ]
            methods = [
                (types[c], strings[n], f"({''.join(protos[p][1])}){protos[p][0]}")
                for c, p, n in (struct.unpack_from("<HHI", raw, m_off + i * 8) for i in range(m_sz))
            ]

            for i in range(c_sz):
                cls_idx, _, _, _, _, _, cdata_off, _ = struct.unpack_from("<IIIIIIII", raw, c_off + i * 32)
                desc = types[cls_idx]
                if desc not in required_classes:
                    continue
                found_classes.add(desc)
                if cdata_off == 0:
                    continue
                pos = cdata_off
                sf_sz, pos = read_uleb128(raw, pos)
                if_sz, pos = read_uleb128(raw, pos)
                dm_sz, pos = read_uleb128(raw, pos)
                vm_sz, pos = read_uleb128(raw, pos)
                f_idx = 0
                for _ in range(sf_sz):
                    d, pos = read_uleb128(raw, pos)
                    _, pos = read_uleb128(raw, pos)
                    f_idx += d
                f_idx = 0
                for _ in range(if_sz):
                    d, pos = read_uleb128(raw, pos)
                    _, pos = read_uleb128(raw, pos)
                    f_idx += d
                    _, ftype, fname = fields[f_idx]
                    if desc.endswith("OverlayHidingGradientBackgroundView;") and ftype == "Landroid/graphics/drawable/GradientDrawable;":
                        overlay_fields.append(fname)
                m_idx = 0
                for _ in range(dm_sz):
                    d, pos = read_uleb128(raw, pos)
                    _, pos = read_uleb128(raw, pos)
                    _, pos = read_uleb128(raw, pos)
                    m_idx += d
                m_idx = 0
                for _ in range(vm_sz):
                    d, pos = read_uleb128(raw, pos)
                    _, pos = read_uleb128(raw, pos)
                    _, pos = read_uleb128(raw, pos)
                    m_idx += d
                    _, mname, msig = methods[m_idx]
                    if desc == "Lcom/spotify/player/model/PlayerState;" and mname == "track" and msig.startswith("()L"):
                        track_methods.append(f"{desc}->{mname}{msig}")
                    if desc == "Lcom/spotify/player/model/ContextTrack;" and mname == "metadata" and msig.startswith("()L"):
                        metadata_methods.append(f"{desc}->{mname}{msig}")

    missing = sorted(required_classes - found_classes)
    if missing:
        raise SystemExit(f"FAIL-CLOSED: missing required classes: {missing}")
    if len(overlay_fields) != 1 or len(track_methods) != 1 or len(metadata_methods) != 1:
        raise SystemExit(
            f"FAIL-CLOSED: candidate counts must be exactly 1: overlay={overlay_fields}, track={track_methods}, metadata={metadata_methods}"
        )

    return {
        "apk": str(apk_path),
        "sha256": sha256,
        "player.overlayDrawable": overlay_fields[0],
        "artwork.currentTrack": track_methods[0],
        "artwork.trackMetadata": metadata_methods[0],
    }


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: python tools/extract_spotify_profile.py <path-to-spotify-base.apk>")
    print(json.dumps(inspect_apk(Path(sys.argv[1])), indent=2))
