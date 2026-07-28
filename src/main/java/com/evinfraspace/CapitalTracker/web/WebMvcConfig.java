package com.evinfraspace.CapitalTracker.web;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Empty form fields become null instead of binding errors for optional money/UUID inputs.
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

	@Override
	public void addFormatters(FormatterRegistry registry) {
		registry.addConverter(new Converter<String, BigDecimal>() {
			@Override
			public BigDecimal convert(String source) {
				if (source == null || source.isBlank()) {
					return null;
				}
				return new BigDecimal(source.trim());
			}
		});
		registry.addConverter(new Converter<String, UUID>() {
			@Override
			public UUID convert(String source) {
				if (source == null || source.isBlank()) {
					return null;
				}
				return UUID.fromString(source.trim());
			}
		});
	}
}
