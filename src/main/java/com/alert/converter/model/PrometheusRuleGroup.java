package com.alert.converter.model;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class PrometheusRuleGroup {
    private String name;
    private String interval;
    private List<PrometheusAlertRule> rules;
}