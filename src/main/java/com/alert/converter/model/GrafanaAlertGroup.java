package com.alert.converter.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GrafanaAlertGroup {
    
    @JsonProperty("name")
    private String name;
    
    @JsonProperty("interval")
    private String interval;
    
    @JsonProperty("rules")
    private List<GrafanaAlertRule> rules;
    
    @JsonProperty("folderUid")
    private String folderUid;
    
    @JsonProperty("orgId")
    private Integer orgId;

}