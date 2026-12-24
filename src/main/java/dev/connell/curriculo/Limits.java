package dev.connell.curriculo;

import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The daily limits: CVs for each visitor, and CVs and spending for everyone. A day is a UTC day. Counts
 * are held in memory only, so they start again when the app restarts or the host puts it to sleep: the
 * OpenRouter key's own limit is the real safety net.
 */
@Component
class Limits {

    private final int visitorCvs;
    private final int dailyCvs;
    private final BigDecimal dailyUsd;
    private final String clientIpHeader;
    // Changed by tests.
    Clock clock = Clock.systemUTC();

    private final Map<String, Integer> visitors = new HashMap<>();
    private LocalDate day;
    private int cvs;
    private BigDecimal spent;

    Limits(@Value("${limits.visitor-cvs-per-day}") int visitorCvs,
            @Value("${limits.daily-cvs}") int dailyCvs,
            @Value("${limits.daily-usd}") BigDecimal dailyUsd,
            @Value("${limits.client-ip-header}") String clientIpHeader) {
        this.visitorCvs = visitorCvs;
        this.dailyCvs = dailyCvs;
        this.dailyUsd = dailyUsd;
        this.clientIpHeader = clientIpHeader.strip();
    }

    int visitorCvs() {
        return visitorCvs;
    }

    /**
     * Counts one CV against the visitor and the day, before any AI call, so failed runs count too.
     *
     * @throws ResponseStatusException with status 503 if the day's budget is used up, or 429 if the
     *         visitor's limit is reached
     */
    synchronized void admit(HttpServletRequest request) {
        startNewDay();
        if (cvs >= dailyCvs || spent.compareTo(dailyUsd) >= 0) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The AI budget is used up");
        }
        var visitor = visitor(request);
        if (visitors.getOrDefault(visitor, 0) >= visitorCvs) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Daily limit reached");
        }
        visitors.merge(visitor, 1, Integer::sum);
        cvs++;
    }

    /** Adds what one AI call cost. A null cost, when the provider didn't say, adds nothing. */
    synchronized void spend(BigDecimal usd) {
        startNewDay();
        if (usd != null) {
            spent = spent.add(usd);
        }
    }

    private void startNewDay() {
        var today = LocalDate.now(clock);
        if (!today.equals(day)) {
            day = today;
            visitors.clear();
            cvs = 0;
            spent = BigDecimal.ZERO;
        }
    }

    /**
     * The visitor's address. X-Forwarded-For is never read, because a visitor can send their own. Behind
     * a proxy, the configured header must be one that the proxy always overwrites.
     */
    private String visitor(HttpServletRequest request) {
        var address = clientIpHeader.isEmpty() ? null : request.getHeader(clientIpHeader);
        if (address == null || address.isBlank()) {
            address = request.getRemoteAddr();
        }
        address = address.strip();
        // One IPv6 user usually has a whole /64 to choose addresses from. Only text with a colon is
        // parsed, so that nothing is ever looked up in DNS.
        if (address.contains(":")) {
            try {
                var bytes = InetAddress.getByName(address).getAddress();
                if (bytes.length == 16) {
                    return HexFormat.of().formatHex(Arrays.copyOf(bytes, 8));
                }
            } catch (UnknownHostException e) {
                // Not an address, so it is counted as it is.
            }
        }
        return address;
    }
}
