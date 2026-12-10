package nyu.cs6103.courtwatch.web;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;
import java.util.Set;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import jakarta.servlet.http.HttpServletRequest;
import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.schedule.DailySheetCode;
import nyu.cs6103.courtwatch.schedule.VenueRepository;

/** Links and QR codes that open a page of this site on a phone. Only this site's own pages are encoded. */
@RestController
public class ShareController {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "0:0:0:0:0:0:0:1", "[::1]");

    private final CourtWatchProperties properties;
    private final DailySheetCode sheetCodes;
    private final VenueRepository venues;
    private final Clock clock;

    public ShareController(CourtWatchProperties properties, DailySheetCode sheetCodes, VenueRepository venues, Clock clock) {
        this.properties = properties;
        this.sheetCodes = sheetCodes;
        this.venues = venues;
        this.clock = clock;
    }

    @GetMapping("/api/public/share")
    public Map<String, String> share(@RequestParam(defaultValue = "/") String path, HttpServletRequest request) {
        return Map.of("url", url(path, request));
    }

    @GetMapping(path = "/api/public/qr.svg", produces = "image/svg+xml")
    public ResponseEntity<String> qr(@RequestParam(defaultValue = "/") String path, HttpServletRequest request) {
        return svg(url(path, request));
    }

    /** The QR code to print on a venue's paper sheet for one day (administrators print sheets ahead of time). */
    @GetMapping(path = "/api/admin/venues/{slug}/sheet-qr.svg", produces = "image/svg+xml")
    public ResponseEntity<String> sheetQr(@PathVariable String slug, @RequestParam LocalDate date, HttpServletRequest request) {
        return svg(sheetCodes.link(url("/", request), venues.requireSlug(slug).slug(), date));
    }

    /** Demo only: today's sheet code, so a synthetic test photo can show it like a photo of the real sheet. */
    @GetMapping(path = "/api/reports/demo-sheet-qr.svg", produces = "image/svg+xml")
    public ResponseEntity<String> demoSheetQr(@RequestParam String venue, HttpServletRequest request) {
        if (!properties.demoMode()) {
            throw ApiException.notFound("Not found.");
        }
        return svg(sheetCodes.link(url("/", request), venues.requireSlug(venue).slug(), LocalDate.now(clock)));
    }

    private static ResponseEntity<String> svg(String text) {
        BitMatrix matrix;
        try {
            // Level M survives a creased or slightly blurred printout better than the default L.
            matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.MARGIN, 2, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
        } catch (WriterException exception) {
            throw ApiException.badRequest("That link is too long for a QR code.");
        }
        StringBuilder svg = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ")
                .append(matrix.getWidth()).append(' ').append(matrix.getHeight())
                .append("\" shape-rendering=\"crispEdges\"><rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path fill=\"#000\" d=\"");
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                if (matrix.get(x, y)) {
                    svg.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
                }
            }
        }
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/svg+xml"))
                .body(svg.append("\"/></svg>").toString());
    }

    private String url(String path, HttpServletRequest request) {
        if (!path.startsWith("/") || path.startsWith("//") || path.length() > 300) {
            throw ApiException.badRequest("Only pages of this site can be shared.");
        }
        if (StringUtils.hasText(properties.publicUrl())) {
            return properties.publicUrl().replaceAll("/+$", "") + path;
        }
        String host = request.getServerName();
        if (LOCAL_HOSTS.contains(host)) {
            host = lanAddress();
        }
        int port = request.getServerPort();
        boolean defaultPort = (request.getScheme().equals("http") && port == 80)
                || (request.getScheme().equals("https") && port == 443);
        return request.getScheme() + "://" + host + (defaultPort ? "" : ":" + port) + path;
    }

    /** This computer's address on the local network, so a phone on the same Wi-Fi can open the page. */
    private static String lanAddress() {
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!network.isUp() || network.isLoopback() || network.isVirtual()) {
                    continue;
                }
                for (InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (SocketException ignored) {
            // Fall back to localhost below.
        }
        return "localhost";
    }
}
