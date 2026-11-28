package uk.daviduk.swop.quality

/**
 * Public LibreSpeed servers the user can pick to fill the test server field. None is
 * used unless picked, so SwOp still has no default server.
 *
 * Taken from LibreSpeed's public list (https://librespeed.org/backend-servers/servers.php),
 * keeping the UK server first and the nearest mainland ones as fallbacks. All four
 * answered a 1 MB download on 27 November 2026. They are run by hosting companies, not
 * by SwOp or LibreSpeed, and may change or go away; update this list from the public
 * one when they do. garbage.php ignores Range, so the byte and time caps end each
 * download. ckSize=4 asks for 4 MB, more than the largest test level reads.
 */
object LibreSpeedServers {

    data class Server(val name: String, val url: String)

    val LIST = listOf(
        Server("London, UK (Clouvider)", "https://lon.speedtest.clouvider.net/backend/garbage.php?ckSize=4"),
        Server("Amsterdam, Netherlands (Clouvider)", "https://ams.speedtest.clouvider.net/backend/garbage.php?ckSize=4"),
        Server("Amsterdam, Netherlands (Sharktech)", "https://amsspeed.sharktech.net/backend/garbage.php?ckSize=4"),
        Server("Frankfurt, Germany (Clouvider)", "https://fra.speedtest.clouvider.net/backend/garbage.php?ckSize=4"),
    )
}
