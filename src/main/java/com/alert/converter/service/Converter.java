package com.alert.converter.service;

import com.alert.converter.converter.AlertRuleConverter;
import com.alert.converter.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.DumperOptions;

import javax.annotation.Resource;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.*;

@Slf4j
@Component
public class Converter {
    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${garafan.authorization:}")
    private String authorization;

    @Resource
    RestTemplate restTemplate;
    
    public void converter() {
        String outputFile = "temp/prom_alert.yml";
        
        try {
            log.info("Output Prometheus rules to: {}", outputFile);
            
            // 读取Grafana告警规则（分组格式）
            Map<String, List<GrafanaAlertGroup>> grafanaGroupsMap = this.readGrafanaAlertGroups();

            // 转换为Prometheus规则组
            List<Map<String, Object>> prometheusGroups = this.convertAllGroups(grafanaGroupsMap);
            
            // 写入Prometheus规则文件
            this.writePrometheusRules(outputFile, prometheusGroups);
            
            log.info("Conversion completed successfully! prometheusGroups.size(): {}", prometheusGroups.size());

        } catch (Exception e) {
            log.error("Error during conversion: {}", e.getMessage(), e);
        }
    }
    
    /**
     * 读取Grafana告警规则文件（分组格式）
     */
    private Map<String, List<GrafanaAlertGroup>> readGrafanaAlertGroups() throws IOException {
        String content = this.getAlertRule();
        // 方法1：使用TypeReference（推荐）
        try {
            return objectMapper.readValue(content, new TypeReference<Map<String, List<GrafanaAlertGroup>>>() {});
        } catch (Exception e) {
            log.error("TypeReference method failed, trying alternative method: {}", e.getMessage(), e);
            // 方法2：逐步解析JSON结构
            return readGrafanaAlertGroupsAlternative(content);
        }
    }
    
    /**
     * 备用的JSON解析方法
     */
    private Map<String, List<GrafanaAlertGroup>> readGrafanaAlertGroupsAlternative(String content) throws IOException {
        JsonNode rootNode = objectMapper.readTree(content);
        Map<String, List<GrafanaAlertGroup>> result = new HashMap<>();
        
        Iterator<Map.Entry<String, JsonNode>> fields = rootNode.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String groupName = entry.getKey();
            JsonNode groupArray = entry.getValue();
            
            if (groupArray.isArray()) {
                List<GrafanaAlertGroup> groups = new ArrayList<>();
                for (JsonNode groupNode : groupArray) {
                    GrafanaAlertGroup group = objectMapper.treeToValue(groupNode, GrafanaAlertGroup.class);
                    groups.add(group);
                }
                result.put(groupName, groups);
            }
        }
        
        return result;
    }
    
    /**
     * 转换所有告警组
     */
    private List<Map<String, Object>> convertAllGroups(Map<String, List<GrafanaAlertGroup>> grafanaGroupsMap) {
        List<Map<String, Object>> prometheusGroups = new ArrayList<>();

        for (Map.Entry<String, List<GrafanaAlertGroup>> entry : grafanaGroupsMap.entrySet()) {
            for (GrafanaAlertGroup grafanaGroup : entry.getValue()) {
                try {
                    PrometheusRuleGroup prometheusGroup = AlertRuleConverter.convertGroup(grafanaGroup);
                    if (prometheusGroup != null && prometheusGroup.getRules() != null && !prometheusGroup.getRules().isEmpty()) {

                        // 转换为Map格式
                        Map<String, Object> groupMap = new HashMap<>();
                        groupMap.put("name", prometheusGroup.getName());
                        groupMap.put("interval", prometheusGroup.getInterval());

                        // 转换rules为Map列表
                        List<Map<String, Object>> rulesList = new ArrayList<>();
                        for (PrometheusAlertRule rule : prometheusGroup.getRules()) {
                            Map<String, Object> ruleMap = new HashMap<>();
                            ruleMap.put("alert", rule.getAlert());
                            ruleMap.put("expr", rule.getExpr());
                            ruleMap.put("for", rule.getFor_());

                            // 过滤掉空的labels和annotations
                            if (rule.getLabels() != null && !rule.getLabels().isEmpty()) {
                                Map<String, String> map = rule.getLabels();
                                Map<String, String> newMap = new HashMap<>();
                                for (Map.Entry<String, String> labelEntry : map.entrySet()) {
                                    String key = labelEntry.getKey();
                                    String value = labelEntry.getValue();
                                    // 替换 "-" 为 "_"
                                    String newKey = key.contains("-") ? key.replace("-", "_") : key;
                                    newMap.put(newKey, value);
                                }
                                map.clear();
                                map.putAll(newMap);
                                ruleMap.put("labels", map);
                            }
                            if (rule.getAnnotations() != null && !rule.getAnnotations().isEmpty()) {
                                Map<String, String> map = rule.getAnnotations();
                                Map<String, String> newMap = new HashMap<>();
                                for (Map.Entry<String, String> labelEntry : map.entrySet()) {
                                    String key = labelEntry.getKey();
                                    String value = labelEntry.getValue();
                                    // 替换 "-" 为 "_"
                                    String newKey = key.contains("-") ? key.replace("-", "_") : key;
                                    newMap.put(newKey, value);
                                }
                                map.clear();
                                map.putAll(newMap);
                                ruleMap.put("annotations", map);
                            }

                            rulesList.add(ruleMap);
                        }

                        groupMap.put("rules", rulesList);
                        prometheusGroups.add(groupMap);

                        log.info("Successfully converted group: {}", grafanaGroup.getName());
                    }
                } catch (Exception e) {
                    log.error("Failed to convert group: {}, error: {}", grafanaGroup.getName(), e.getMessage(), e);
                }
            }
        }

        return prometheusGroups;
    }
    
    /**
     * 写入Prometheus规则文件
     */
    private void writePrometheusRules(String filePath, List<Map<String, Object>> groups) throws IOException {
        Map<String, Object> rulesFile = new HashMap<>();
        rulesFile.put("groups", groups);

        // 确保输出目录存在
        File outputFile = new File(filePath);
        outputFile.getParentFile().mkdirs();

        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        Yaml yaml = new Yaml(options);

        try (FileWriter writer = new FileWriter(outputFile)) {
            // 使用自定义的YAML输出格式
            String yamlContent = yaml.dump(rulesFile);

            // 移除可能的Java类名标签
            yamlContent = yamlContent.replaceAll("!![^\\s]+", "");

            // 写入清理后的内容
            writer.write(yamlContent);
        }

        log.info("Rules written to: {}", filePath);
    }


    private String getAlertRule() {
        authorization = "Bearer " + authorization;
        String alertRuleUrl = "https://grafana-dev.cfhy.work/api/ruler/grafana/api/v1/rules";
        HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.add("Authorization", authorization);
        HttpEntity<String> requestEntity = new HttpEntity<>(alertRuleUrl, httpHeaders);
        ResponseEntity<String> responseEntity = restTemplate.exchange(alertRuleUrl, HttpMethod.GET, requestEntity, String.class);
        String body = responseEntity.getBody();
        log.info("getAlertRule responseEntity: {}", body);
        return body;
    }
    
}