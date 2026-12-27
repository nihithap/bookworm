package com.bookworm.catalog.application.service;

import com.bookworm.api.model.BookFormatResponse;
import com.bookworm.api.model.CurrencyResponse;
import com.bookworm.api.model.LanguageResponse;
import com.bookworm.catalog.domain.repository.BookFormatRepository;
import com.bookworm.catalog.domain.repository.CurrencyRepository;
import com.bookworm.catalog.domain.repository.LanguageRepository;
import com.bookworm.catalog.web.mapper.BookFormatMapper;
import com.bookworm.catalog.web.mapper.CurrencyMapper;
import com.bookworm.catalog.web.mapper.LanguageMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only reference lists (BK16 to BK18). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReferenceDataService {

    private final LanguageRepository languages;
    private final BookFormatRepository formats;
    private final CurrencyRepository currencies;
    private final LanguageMapper languageMapper;
    private final BookFormatMapper formatMapper;
    private final CurrencyMapper currencyMapper;

    public List<LanguageResponse> languages() {
        return languageMapper.toLanguageResponseList(languages.findAll(Sort.by("name")));
    }

    public List<BookFormatResponse> bookFormats() {
        return formatMapper.toBookFormatResponseList(formats.findAll(Sort.by("name")));
    }

    public List<CurrencyResponse> currencies() {
        return currencyMapper.toCurrencyResponseList(currencies.findAll(Sort.by("code")));
    }
}
