package com.alert.converter.model;

import lombok.Data;

import java.util.Map;

@Data
public class PrometheusAlertRule {
    private String alert;
    private String expr;
    private String for_;
    private Map<String, String> labels;
    private Map<String, String> annotations;

}