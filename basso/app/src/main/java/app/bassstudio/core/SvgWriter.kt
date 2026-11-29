package app.bassstudio.core

/** Le stesse primitive del telefono, in SVG: per le prove e per esportare. */
object SvgWriter {
    fun write(e: Engraving, fontUrl: String = "Bravura.otf"): String {
        val sb = StringBuilder()
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="${e.width}" height="${e.height}" viewBox="0 0 ${e.width} ${e.height}">""")
        sb.append("""<style>@font-face{font-family:Bravura;src:url('$fontUrl')} .g{font-family:Bravura} .t{font-family:sans-serif}</style>""")
        sb.append("""<rect width="100%" height="100%" fill="#fff"/>""")
        for (p in e.prims) when (p) {
            is PLine -> sb.append("""<line x1="${p.x1}" y1="${p.y1}" x2="${p.x2}" y2="${p.y2}" stroke="${c(p.role)}" stroke-width="${p.w}"/>""")
            is PRect -> sb.append("""<rect x="${p.x}" y="${p.y}" width="${p.w}" height="${p.h}" fill="${c(p.role)}"/>""")
            is PGlyph -> sb.append("""<text class="g" x="${p.x}" y="${p.y}" font-size="${p.size}" fill="${c(p.role)}">&#x${p.glyph.code.toString(16)};</text>""")
            is PText -> sb.append("""<text class="t" x="${p.x}" y="${p.y}" font-size="${p.size}" fill="${c(p.role)}"${if (p.center) " text-anchor=\"middle\"" else ""}${if (p.bold) " font-weight=\"bold\"" else ""}>${esc(p.text)}</text>""")
            is PBeam -> sb.append("""<polygon points="${p.x1},${p.y1 - p.thick / 2} ${p.x2},${p.y2 - p.thick / 2} ${p.x2},${p.y2 + p.thick / 2} ${p.x1},${p.y1 + p.thick / 2}" fill="${c(p.role)}"/>""")
            is PTie -> {
                val d = if (p.up) -p.sp * 0.9f else p.sp * 0.9f
                val mx = (p.x1 + p.x2) / 2
                sb.append("""<path d="M${p.x1},${p.y} Q$mx,${p.y + d * 1.4f} ${p.x2},${p.y} Q$mx,${p.y + d} ${p.x1},${p.y}Z" fill="${c(p.role)}"/>""")
            }
        }
        sb.append("</svg>")
        return sb.toString()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
    private fun c(r: Role) = when (r) {
        Role.INK -> "#111"; Role.MUTED -> "#777"; Role.SELECT -> "rgba(40,100,255,0.15)"; Role.PLAY -> "rgba(255,160,0,0.25)"
        Role.ERROR -> "#c00"; Role.BG -> "#fff"; Role.ACCENT -> "#2464ff"
    }
}
