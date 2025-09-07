package com.alert.converter.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GrafanaAlertRule {
    
    @JsonProperty("uid")
    private String uid;
    
    @JsonProperty("orgID")
    private Integer orgId;
    
    @JsonProperty("folderUID")
    private String folderUid;
    
    @JsonProperty("ruleGroup")
    private String ruleGroup;
    
    @JsonProperty("title")
    private String title;
    
    @JsonProperty("condition")
    private String condition;
    
    // 使用Object类型来适应不同的数据结构
    @JsonProperty("data")
    private Object data;
    
    @JsonProperty("noDataState")
    private String noDataState;
    
    @JsonProperty("execErrState")
    private String execErrState;
    
    @JsonProperty("for")
    private String forDuration;
    
    @JsonProperty("labels")
    private Map<String, String> labels;
    
    @JsonProperty("annotations")
    private Map<String, String> annotations;
    
    // 处理不同的API响应格式
    @JsonProperty("grafana_alert")
    private Map<String, Object> grafanaAlert;
    
    @JsonProperty("apiVersion")
    private Integer apiVersion;
    
    @JsonProperty("kind")
    private String kind;
    
    @JsonProperty("spec")
    private Map<String, Object> spec;

}