package com.serbekun.ss.service.kanji;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.serbekun.ss.domain.models.kanji.KanjiData;
import com.sun.net.httpserver.HttpServer;

class KanjiPageParserTest {

    private static final String PAGE = """
        <html><body>
        <main data-kanji="心">
          <section id="basic-info">
            <div class="text-lg font-bold">heart, mind</div>
            <div class="info-item"><span class="info-label">部首</span>
              <span class="japanese-text">心</span>
              <div class="radical-content"><span class="text-xs">こころ</span></div>
            </div>
            <div class="info-item"><span class="info-label">画数</span><a href="#">4画</a></div>
            <div class="info-item"><span class="info-label">漢検</span><a href="#">10級</a></div>
            <div class="info-item"><span class="info-label">学年</span><a href="#">2年生</a></div>
            <div class="info-item"><span class="info-label">種別</span>
              <a href="#">教育漢字</a><a href="#">常用漢字</a>
            </div>
            <div class="info-item"><span class="info-label">JIS水準</span><span>第1水準</span></div>
          </section>
          <section id="readings">
            <div class="rounded-lg">
              <div class="text-xs font-medium">音読み</div>
              <button class="reading-sound-btn"><span class="reading-text">シン</span></button>
            </div>
            <div class="rounded-lg">
              <div class="text-xs font-medium">訓読み</div>
              <button class="reading-sound-btn"><span class="reading-text">こころ</span></button>
            </div>
          </section>
          <section id="meanings">
            <div class="meaning-item"><span class="meaning-number-inner">1</span><p>heart</p></div>
            <div class="meaning-item"><span class="meaning-number-inner">2</span><p>mind</p></div>
          </section>
          <section id="words">
            <div class="word-card">
              <a class="kanji-char">心</a><a class="kanji-char">臓</a>
              <div class="word-reading">【しんぞう】</div>
              <div class="word-meaning">heart</div>
            </div>
          </section>
        </main>
        </body></html>
        """;

    private static HttpServer server(int status, String body, AtomicReference<String> rawPath) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            if (rawPath != null) rawPath.set(exchange.getRequestURI().getRawPath());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        return server;
    }

    @Test
    void parsesStructuredKanjiPage() {
        KanjiData data = new KanjiPageParser("https://kanji.me/").parse(PAGE);

        assertThat(data.kanji()).isEqualTo("心");
        assertThat(data.meaningsShort()).isEqualTo("heart, mind");
        assertThat(data.basicInfo().radical().kanji()).isEqualTo("心");
        assertThat(data.basicInfo().radical().reading()).isEqualTo("こころ");
        assertThat(data.basicInfo().strokeCount()).isEqualTo(4);
        assertThat(data.basicInfo().kankenLevel()).isEqualTo("10級");
        assertThat(data.basicInfo().grade()).isEqualTo("2年生");
        assertThat(data.basicInfo().categories()).containsExactly("教育漢字", "常用漢字");
        assertThat(data.basicInfo().jisLevel()).isEqualTo("第1水準");
        assertThat(data.readings().onYomi()).containsExactly("シン");
        assertThat(data.readings().kunYomi()).containsExactly("こころ");
        assertThat(data.meanings()).extracting("number").containsExactly(1, 2);
        assertThat(data.meanings()).extracting("text").containsExactly("heart", "mind");
        assertThat(data.words()).hasSize(1);
        assertThat(data.words().get(0).word()).isEqualTo("心臓");
        assertThat(data.words().get(0).reading()).isEqualTo("しんぞう");
        assertThat(data.words().get(0).meaning()).isEqualTo("heart");
        assertThat(data.requestedKanji()).isNull();
        assertThat(data.fetchedAt()).isNull();
    }

    @Test
    void fetchEncodesKanjiAndPopulatesMetadata() throws IOException {
        AtomicReference<String> rawPath = new AtomicReference<>();
        HttpServer server = server(200, PAGE, rawPath);
        try {
            KanjiPageParser parser = new KanjiPageParser(
                "http://localhost:" + server.getAddress().getPort() + "/", Duration.ofSeconds(3));

            KanjiData data = parser.fetch(" 心 ");

            assertThat(rawPath.get()).isEqualTo("/%E5%BF%83");
            assertThat(data.kanji()).isEqualTo("心");
            assertThat(data.requestedKanji()).isEqualTo("心");
            assertThat(data.fetchedAt()).isNotBlank();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void upstreamNotFoundCarriesStatus() throws IOException {
        HttpServer server = server(404, "not found", null);
        try {
            KanjiPageParser parser = new KanjiPageParser(
                "http://localhost:" + server.getAddress().getPort() + "/", Duration.ofSeconds(3));

            assertThatThrownBy(() -> parser.fetch("無"))
                .isInstanceOfSatisfying(KanjiParseException.class,
                    e -> assertThat(e.getUpstreamStatus()).isEqualTo(404));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsMoreThanFiveCodePointsBeforeFetching() {
        KanjiPageParser parser = new KanjiPageParser("http://127.0.0.1:1/", Duration.ofMillis(500));

        assertThatThrownBy(() -> parser.fetch("心臓心臓心臓"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("1-5");
    }

    @Test
    void networkFailureHasNoUpstreamStatus() {
        KanjiPageParser parser = new KanjiPageParser("http://127.0.0.1:1/", Duration.ofMillis(500));

        assertThatThrownBy(() -> parser.fetch("心"))
            .isInstanceOfSatisfying(KanjiParseException.class,
                e -> assertThat(e.getUpstreamStatus()).isNull());
    }
}
