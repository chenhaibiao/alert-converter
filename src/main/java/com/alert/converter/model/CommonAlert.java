package com.alert.converter.model;

import lombok.Data;

import java.util.Map;

@Data
public class CommonAlert {
    private String alertName;
    private String expr;
    private String duration;
    private String severity;
    private String summary;
    private String description;
    private Map<String, String> labels;
    private Map<String, String> annotations;
}