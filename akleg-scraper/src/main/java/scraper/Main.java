package scraper;
import java.io.FileWriter; 
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.openqa.selenium.By;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedCondition;
import org.openqa.selenium.support.ui.WebDriverWait;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import io.github.bonigarcia.wdm.WebDriverManager;


public class Main {

    private static final String BASE_URL = "https://akleg.gov/senate.php";
    private static final Duration IMPLICIT_WAIT = Duration.ofSeconds(6);
    private static final Duration PAGE_WAIT = Duration.ofSeconds(8);

    public static void main(String[] args) {
        System.out.println("Starting AK Leg improved scraper ...");

        WebDriverManager.chromedriver().setup();

        ChromeOptions options = new ChromeOptions();
        WebDriver driver = null;
        try {
            driver = new ChromeDriver(options);
            driver.manage().timeouts().implicitlyWait(IMPLICIT_WAIT);

            driver.get(BASE_URL);
            System.out.println("Loaded main page: " + driver.getTitle());
            new WebDriverWait(driver, PAGE_WAIT).until(
                    (ExpectedCondition<Boolean>) d -> d.getPageSource().length() > 1000
            );

            List<WebElement> anchors = driver.findElements(By.xpath("//a[normalize-space(text())='View More']"));
            if (anchors.isEmpty()) {
                anchors = driver.findElements(By.xpath("//a[contains(@href,'/Member/') or contains(@href,'member.php') or contains(@href,'legislator.php')]"));
            }

            Set<String> hrefs = new LinkedHashSet<>();
            for (WebElement a : anchors) {
                try {
                    String href = a.getAttribute("href");
                    if (href != null && !href.trim().isEmpty()) hrefs.add(href.trim());
                } catch (StaleElementReferenceException ignored) {}
            }

            System.out.println("Found " + hrefs.size() + " member links.");

            List<Senator> output = new ArrayList<>();
            int count = 0;
            for (String memberUrl : hrefs) {
                count++;
                System.out.printf("[%d/%d] Visiting: %s%n", count, hrefs.size(), memberUrl);
                try {
                    driver.get(memberUrl);
                    new WebDriverWait(driver, PAGE_WAIT).until(
                            (ExpectedCondition<Boolean>) d -> d.getPageSource().length() > 800
                    );
                    String pageText = driver.getPageSource();

                    Senator s = new Senator();
                    s.url = memberUrl;
                    s.title = "Senator";

                    s.name = improvedExtractName(driver, pageText);

                    s.party = extractLabelRegex(pageText, "(?i)Party[:\\s]*([^<\\r\\n]{1,60})");
                    s.party = sanitizeSingleValue(s.party);

                    s.position = extractLabelRegex(pageText, "(?i)District[:\\s]*([^<\\r\\n]{1,60})");
                    s.position = sanitizeSingleValue(s.position);

                    s.email = "";
                    try {
                        WebElement mail = driver.findElement(By.xpath("//a[starts-with(@href,'mailto:')]"));
                        String href = mail.getAttribute("href");
                        if (href != null && href.startsWith("mailto:")) s.email = href.replace("mailto:", "").trim();
                        if (s.email.isEmpty()) s.email = mail.getText().trim();
                    } catch (Exception ignored) {}

                    s.phone = "";
                    s.address = "";

                    if (pageText.contains("Session Contact")) {
                        String block = grabBlockAfter(pageText, "Session Contact");
                        parseAddressAndPhoneFromBlock(block, s);
                    }

                    if ((s.address == null || s.address.isBlank()) && pageText.contains("Interim Contact")) {
                        String block = grabBlockAfter(pageText, "Interim Contact");
                        parseAddressAndPhoneFromBlock(block, s);
                    }

                    if (s.phone.isBlank()) {
                        String p = extractLabelRegex(pageText, "(?i)Phone[:\\s]*([0-9\\-\\(\\)\\. ]{7,30})");
                        if (p != null && !p.isBlank()) s.phone = p.trim();
                    }

                    if ((s.name == null || s.name.isBlank()) && s.email != null && s.email.contains("@")) {
                        s.name = nameFromEmail(s.email);
                    }

                    s.name = (s.name == null) ? "" : s.name.trim();
                    s.party = (s.party == null) ? "" : s.party.trim();
                    s.position = (s.position == null) ? "" : s.position.trim();
                    s.address = (s.address == null) ? "" : s.address.trim();
                    s.phone = (s.phone == null) ? "" : s.phone.trim();
                    s.email = (s.email == null) ? "" : s.email.trim();
                    s.url = (s.url == null) ? "" : s.url.trim();

                    System.out.printf(" -> Extracted: name=\"%s\" | party=\"%s\" | district=\"%s\" | phone=\"%s\" | email=\"%s\"%n",
                            s.name, s.party, s.position, s.phone, s.email);

                    output.add(s);

                    Thread.sleep(600 + new Random().nextInt(600));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception ex) {
                    System.err.println("Error while parsing " + memberUrl + " : " + ex.getMessage());
                }
            }

            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            try (FileWriter fw = new FileWriter("output.json", false)) {
                gson.toJson(output, fw);
            }
            System.out.println("Wrote output.json with " + output.size() + " records.");

        } catch (WebDriverException wde) {
            System.err.println("WebDriver error: " + wde.getMessage());
        } catch (Exception e) {
            System.err.println("Unexpected error: " + e.getMessage());
        } finally {
            if (driver != null) {
                try { driver.quit(); } catch (Exception ignored) {}
            }
        }
    }

private static String improvedExtractName(WebDriver driver, String pageText) {
    // 1) Try email-derived name first (preferred)
    try {
        List<WebElement> mailEls = driver.findElements(By.xpath("//a[starts-with(@href,'mailto:')]"));
        if (!mailEls.isEmpty()) {
            for (WebElement mail : mailEls) {
                try {
                    String href = mail.getAttribute("href");
                    if (href != null && href.startsWith("mailto:")) {
                        String email = href.replace("mailto:", "").trim();
                        String nm = nameFromEmail(email);
                        if (nm != null && !nm.isBlank()) return nm;
                    }
                } catch (Exception ignored) {}
            }
        }
    } catch (Exception ignored) {}

    try {
        List<WebElement> headings = driver.findElements(By.xpath("//h1|//h2|//h3"));
        for (WebElement h : headings) {
            String t = h.getText().trim();
            if (t.isEmpty()) continue;

            String up = t.toUpperCase(Locale.ROOT);

            if (up.contains("WHO REPRESENTS") || up.contains("WHO REPRESENTS ME") ||
                up.contains("QUICK LINKS") || up.contains("CONTACT US") ||
                up.contains("LEGISLATURE") || up.contains("SEARCH") ) {
                continue;
            }

            if (t.length() < 3 || t.length() > 80) continue;
            if (!t.matches("^[A-Za-z .'\\-]+$")) continue;

            String clean = t.replaceAll("(?i)^Senator\\s+", "").trim();
            if (clean.matches("^[A-Za-z]{2,}([ '-][A-Za-z]{2,})+")) return clean;
            if (clean.split("\\s+").length == 1 && clean.length() > 2) return clean;
        }
    } catch (Exception ignored) {}

    try {
        String candidate = extractLabelRegex(pageText, "(?m)^([A-Z][A-Za-z .'\\-]{2,60})$");
        if (candidate != null && candidate.length() > 2 && candidate.length() < 80) {
            String up = candidate.toUpperCase(Locale.ROOT);
            if (!up.contains("QUICK LINKS") && !up.contains("WHO REPRESENTS")) {
                return candidate.trim();
            }
        }
    } catch (Exception ignored) {}

    return "";
}


    private static String nameFromEmail(String email) {
        try {
            String local = email.split("@")[0];
            local = local.replaceAll("(?i)^senator\\.|^sen\\.|^rep\\.|^representative\\.", "");
            String[] parts = local.split("[._]");
            StringBuilder out = new StringBuilder();
            for (String p : parts) {
                if (p.isBlank()) continue;
                String piece = p.trim();
                piece = piece.substring(0, 1).toUpperCase() + piece.substring(1).toLowerCase();
                if (out.length() > 0) out.append(" ");
                out.append(piece);
            }
            return out.toString().trim();
        } catch (Exception ignored) {}
        return "";
    }

    private static String extractLabelRegex(String text, String regex) {
        try {
            Pattern p = Pattern.compile(regex);
            Matcher m = p.matcher(text);
            if (m.find()) {
                String val = m.group(1);
                if (val == null) return "";
                return val.replaceAll("\\s+", " ").trim();
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static String sanitizeSingleValue(String v) {
        if (v == null) return "";
        String t = v.trim();
        if (t.length() > 120) {
            int p = Math.min(
                    (t.indexOf('.') >= 0 ? t.indexOf('.') : Integer.MAX_VALUE),
                    (t.indexOf('\n') >= 0 ? t.indexOf('\n') : Integer.MAX_VALUE)
            );
            if (p != Integer.MAX_VALUE && p > 0) t = t.substring(0, p).trim();
            if (t.length() > 120) t = t.substring(0, 120).trim();
        }
        if (t.contains("\n")) t = t.split("\\r?\\n")[0].trim();
        return t;
    }

    private static String grabBlockAfter(String pageText, String label) {
        try {
            int idx = pageText.indexOf(label);
            if (idx < 0) return "";
            String after = pageText.substring(idx + label.length());
            int len = Math.min(after.length(), 1200);
            after = after.substring(0, len);
            int stop = after.indexOf("\n\n");
            if (stop > 0) after = after.substring(0, stop);
            return after.trim();
        } catch (Exception ignored) {}
        return "";
    }

private static String extractRegex(String text, String regex) {
    if (text == null || regex == null) return "";
    try {
        Pattern p = Pattern.compile(regex);
        Matcher m = p.matcher(text);
        if (m.find()) {
            String g = m.group(1);
            return g == null ? "" : g.trim();
        }
    } catch (Exception ignored) {}
    return "";
}

private static void parseAddressAndPhoneFromBlock(String blockHtml, Senator s) {
    if (blockHtml == null || blockHtml.isBlank()) return;

    Document doc = Jsoup.parse(blockHtml);

    final String phoneRegex = "(?i)Phone[:\\s]*([0-9\\-\\(\\)\\. ]{7,30})";
    final String emailRegex = "(?i)([A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,6})";
    final Pattern zipPattern = Pattern.compile("\\b\\d{5}\\b");
    final Pattern addrHint = Pattern.compile("(?i)\\b(room|po box|p\\.o\\. box|street|st\\.|ave|avenue|blvd|lane|rd\\.|road|juneau|anchorage|ak|alaska|suite|sq\\.|plaza)\\b");

    String candidateText = "";
    Elements strongs = doc.select("strong");
    for (Element st : strongs) {
        String stText = st.text().trim();
        if (stText.equalsIgnoreCase("Session Contact") || stText.equalsIgnoreCase("Interim Contact")) {
            StringBuilder sb = new StringBuilder();
            for (org.jsoup.nodes.Node sib = st.nextSibling(); sib != null; sib = sib.nextSibling()) {
                if (sib instanceof Element && ((Element) sib).tagName().equalsIgnoreCase("strong")) break;
                String t = Jsoup.parse(sib.outerHtml() == null ? sib.toString() : sib.outerHtml()).text();
                if (!t.isBlank()) {
                    if (sb.length() > 0) sb.append("\n");
                    sb.append(t.trim());
                }
            }
            if (sb.length() > 0) {
                candidateText = sb.toString();
                break; 
            }
        }
    }

    if (candidateText.isBlank()) {
        candidateText = doc.text();
    }

    candidateText = candidateText.replaceAll("[\\u00A0\\u2007\\u202F]+", " ").replaceAll("\\s+"," ").trim();

    String phone = extractRegex(candidateText, phoneRegex);
    if (phone != null && !phone.isBlank()) s.phone = phone.trim();

    String em = extractRegex(candidateText, emailRegex);
    if (em != null && !em.isBlank()) s.email = em.trim();

    String[] rawParts = candidateText.split("\\r?\\n|\\|\\||(?<=, )"); // keep pieces roughly separated
    List<String> goodParts = new ArrayList<>();

    for (String part : rawParts) {
        if (part == null) continue;
        String p = part.trim();
        if (p.isEmpty()) continue;

        if (p.matches("(?i).*(Session Contact|Interim Contact|Phone:|Email:|Fax:|Contact:).*")) continue;

        if (p.length() > 120) continue;

        if (p.matches("(?i).*\\b(is|was|served|represent|former|born|graduate|graduated|career|worked|family|elected|after|since|joined|leader|teacher|lawyer)\\b.*")) {
            continue;
        }

        boolean looksLikeAddress = zipPattern.matcher(p).find() || addrHint.matcher(p).find() || p.matches(".*\\d{1,}.*");
        if (looksLikeAddress) {
            goodParts.add(p);
            continue;
        }

        if (p.matches("(?i).*\\b(AK|Alaska)\\b.*") && p.length() < 80) {
            goodParts.add(p);
            continue;
        }

        if (goodParts.size() < 2 && p.length() < 80) {
            goodParts.add(p);
        }
    }

    String finalAddr = goodParts.stream().limit(3).collect(Collectors.joining(", ")).trim();
    if (!finalAddr.isEmpty()) s.address = finalAddr;
}
}
