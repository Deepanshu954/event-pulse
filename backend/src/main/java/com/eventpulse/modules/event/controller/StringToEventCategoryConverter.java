package com.eventpulse.modules.event.controller;

import com.eventpulse.modules.event.domain.EventCategory;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class StringToEventCategoryConverter implements Converter<String, EventCategory> {

    @Override
    public EventCategory convert(String source) {
        return EventCategory.fromString(source);
    }
}
