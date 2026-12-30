package com.serbekun.ss.service.kanji;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.serbekun.ss.domain.models.kanji.BasicInfo;
import com.serbekun.ss.domain.models.kanji.KanjiData;
import com.serbekun.ss.domain.models.kanji.Readings;

class KanjiServiceTest {

    private final KanjiPageParser parser = mock(KanjiPageParser.class);
    private final KanjiService service = new KanjiService(parser);

    private static KanjiData data(String kanji) {
        return new KanjiData(kanji, "heart", new BasicInfo(null, null, null, null, List.of(), null),
            new Readings(List.of(), List.of()), List.of(), List.of(), kanji, "2026-01-01T00:00:00Z");
    }

    @Test
    void trimsInputAndDelegatesToParser() {
        when(parser.fetch("心")).thenReturn(data("心"));

        KanjiData result = service.lookup("  心  ");

        assertThat(result.kanji()).isEqualTo("心");
        verify(parser).fetch("心");
    }

    @Test
    void allowsUpToFiveHanCharacters() {
        when(parser.fetch("心臓")).thenReturn(data("心臓"));

        assertThat(service.lookup("心臓").requestedKanji()).isEqualTo("心臓");
        verify(parser).fetch("心臓");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "心臓心臓心臓", "abc", "心a", "こころ", "心 臓"})
    void rejectsInvalidInputWithoutCallingParser(String input) {
        assertThatThrownBy(() -> service.lookup(input))
            .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(parser);
    }

    @Test
    void unparsablePageBecomesParseException() {
        when(parser.fetch("心")).thenReturn(data(null));

        assertThatThrownBy(() -> service.lookup("心"))
            .isInstanceOf(KanjiParseException.class)
            .hasMessageContaining("did not contain a kanji");
    }

    @Test
    void propagatesUpstreamFailure() {
        when(parser.fetch("心")).thenThrow(new KanjiParseException("HTTP 503", 503));

        assertThatThrownBy(() -> service.lookup("心"))
            .isInstanceOfSatisfying(KanjiParseException.class,
                e -> assertThat(e.getUpstreamStatus()).isEqualTo(503));
    }
}
