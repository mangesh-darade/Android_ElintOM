package com.elintpos.wrapper.printer

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Manual check: set ELINT_RENDER_DIR to a folder of *.in.html captured from the
 * POS print path; writes the HTML the printer WebView would draw at 576/384 dots.
 */
class K8ReportRenderDump {
    @Test
    fun dumpRenderedHtml() {
        val dir = System.getenv("ELINT_RENDER_DIR")?.let(::File)
        assumeTrue(dir != null && dir.isDirectory)
        dir!!.listFiles { f -> f.name.endsWith(".in.html") }!!.forEach { input ->
            for (width in listOf(576, 384)) {
                val out = File(dir, input.name.removeSuffix(".in.html") + ".$width.html")
                out.writeText(K8BillBitmap.tightenViewport(input.readText(), width))
            }
        }
    }
}
