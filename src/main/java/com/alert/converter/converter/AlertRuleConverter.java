package com.alert.converter.converter;

import com.alert.converter.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.extern.slf4j.Slf4j;

import java.util.*;

@Slf4j
public class AlertRuleConverter {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 转换Grafana告警组到Prometheus告警组
     */
    public static PrometheusRuleGroup convertGroup(GrafanaAlertGroup grafanaGroup) {
        if (grafanaGroup == null) {
            return null;
        }

        PrometheusRuleGroup prometheusGroup = new PrometheusRuleGroup();
        prometheusGroup.setName(grafanaGroup.getName() != null ? grafanaGroup.getName() : "default-group");
        prometheusGroup.setInterval(convertInterval(grafanaGroup.getInterval()));

        List<PrometheusAlertRule> prometheusRules = new ArrayList<>();
        if (grafanaGroup.getRules() != null) {
            for (GrafanaAlertRule grafanaRule : grafanaGroup.getRules()) {
                try {
                    PrometheusAlertRule promRule = convertGrafanaToPrometheus(grafanaRule);
                    if (promRule != null && promRule.getExpr() != null && !promRule.getExpr().isEmpty()) {
                        prometheusRules.add(promRule);
                        log.info("Successfully converted rule: " + promRule.getAlert());
                    }
                } catch (Exception e) {
                    log.error("Error converting rule: " + e.getMessage());
                    e.printStackTrace();
                }
            }
        }

        prometheusGroup.setRules(prometheusRules);
        return prometheusGroup;
    }

    /**
     * 转换表达式
     */
    private static String convertExpression(GrafanaAlertRule grafanaRule) {
        if (grafanaRule == null) {
            return "";
        }

        try {
            // 优先使用grafana_alert字段中的数据
            if (grafanaRule.getGrafanaAlert() != null) {
                Map<String, Object> grafanaAlert = grafanaRule.getGrafanaAlert();
                if (grafanaAlert.containsKey("data")) {
                    Object data = grafanaAlert.get("data");
                    String condition = grafanaAlert.containsKey("condition") ?
                            grafanaAlert.get("condition").toString() : "C";
                    return buildPrometheusExpressionFromGrafanaData(data, condition);
                }
            }

            // 如果没有grafana_alert，尝试使用顶层的data字段
            if (grafanaRule.getData() != null) {
                return buildPrometheusExpressionFromGrafanaData(grafanaRule.getData(), grafanaRule.getCondition());
            }

            log.error("No expression data found in rule: {}", grafanaRule.getTitle());
            return "";

        } catch (Exception e) {
            log.error("Error converting expression for rule: {}-{}",grafanaRule.getTitle(), e.getMessage(), e);
            return "";
        }
    }

    /**
     * 从Grafana数据构建Prometheus表达式
     */
    /**
     * 从Grafana数据构建Prometheus表达式（包含阈值）
     */
    @SuppressWarnings("unchecked")
    private static String buildPrometheusExpressionFromGrafanaData(Object data, String conditionRefId) {
        if (data == null) return "";

        try {
            List<Map<String, Object>> dataList = convertDataToList(data);
            if (dataList == null || dataList.isEmpty()) {
                return "";
            }

            // 构建表达式映射
            Map<String, String> expressionMap = new HashMap<>();
            Map<String, ThresholdCondition> thresholdMap = new HashMap<>();

            // 首先处理所有基础查询（非表达式类型）
            for (Map<String, Object> dataItem : dataList) {
                String refId = getStringValue(dataItem, "refId");
                Map<String, Object> model = getModel(dataItem);

                if (model != null) {
                    String expr = getStringValue(model, "expr");
                    if (expr != null && !expr.isEmpty()) {
                        expressionMap.put(refId, expr);
                        System.out.println("Base query " + refId + ": " + expr);
                    }
                }
            }

            // 处理reduce表达式
            for (Map<String, Object> dataItem : dataList) {
                String refId = getStringValue(dataItem, "refId");
                Map<String, Object> model = getModel(dataItem);

                if (model != null && "reduce".equals(getStringValue(model, "type"))) {
                    String expression = buildReduceExpression(model, expressionMap);
                    if (expression != null && !expression.isEmpty()) {
                        expressionMap.put(refId, expression);
                        log.info("Reduce expression " + refId + ": " + expression);
                    }
                }
            }

            // 处理threshold表达式并提取阈值条件
            for (Map<String, Object> dataItem : dataList) {
                String refId = getStringValue(dataItem, "refId");
                Map<String, Object> model = getModel(dataItem);

                if (model != null && "threshold".equals(getStringValue(model, "type"))) {
                    ThresholdCondition threshold = extractThresholdCondition(model);
                    if (threshold != null) {
                        thresholdMap.put(refId, threshold);
                        log.info("Threshold condition " + refId + ": " + threshold);
                    }
                }
            }

            // 构建最终的表达式（基础表达式 + 阈值比较）
            if (expressionMap.containsKey(conditionRefId) && thresholdMap.containsKey(conditionRefId)) {
                String baseExpression = expressionMap.get(conditionRefId);
                ThresholdCondition threshold = thresholdMap.get(conditionRefId);
                return baseExpression + " " + threshold.getOperator() + " " + threshold.getValue();
            }

            // 如果conditionRefId没有对应的表达式，尝试找到基础表达式和阈值
            String baseExpression = "";
            ThresholdCondition threshold = null;

            // 查找基础表达式
            for (String refId : expressionMap.keySet()) {
                if (!"A".equals(refId) && !"B".equals(refId) && !"C".equals(refId)) {
                    baseExpression = expressionMap.get(refId);
                    break;
                }
            }
            if (baseExpression.isEmpty() && expressionMap.containsKey("A")) {
                baseExpression = expressionMap.get("A");
            }

            // 查找阈值
            for (ThresholdCondition t : thresholdMap.values()) {
                threshold = t;
                break;
            }

            if (!baseExpression.isEmpty() && threshold != null) {
                return baseExpression + " " + threshold.getOperator() + " " + threshold.getValue();
            }

            // 如果只有基础表达式没有阈值，添加默认比较
            if (!baseExpression.isEmpty()) {
                return baseExpression + " > 0";
            }

            return "";

        } catch (Exception e) {
            log.error("Error building Prometheus expression: {}", e.getMessage(), e);
            return "";
        }
    }

    /**
     * 从threshold model提取阈值条件
     */
    @SuppressWarnings("unchecked")
    private static ThresholdCondition extractThresholdCondition(Map<String, Object> model) {
        try {
            Object conditionsObj = model.get("conditions");
            if (conditionsObj instanceof List) {
                List<Map<String, Object>> conditions = (List<Map<String, Object>>) conditionsObj;
                if (!conditions.isEmpty()) {
                    Map<String, Object> firstCondition = conditions.get(0);
                    Object evaluatorObj = firstCondition.get("evaluator");

                    if (evaluatorObj instanceof Map) {
                        Map<String, Object> evaluator = (Map<String, Object>) evaluatorObj;
                        String evalType = getStringValue(evaluator, "type");
                        Object paramsObj = evaluator.get("params");

                        String thresholdValue = "0";
                        if (paramsObj instanceof List) {
                            List<Object> params = (List<Object>) paramsObj;
                            if (!params.isEmpty()) {
                                thresholdValue = params.get(0).toString();
                            }
                        }

                        String operator = getComparisonOperator(evalType);
                        return new ThresholdCondition(operator, thresholdValue);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Error extracting threshold condition: " + e.getMessage());
        }

        return new ThresholdCondition(">", "0");
    }

    /**
     * 构建reduce表达式
     */
    private static String buildReduceExpression(Map<String, Object> model, Map<String, String> expressionMap) {
        String expressionRef = getStringValue(model, "expression");
        String reducer = getStringValue(model, "reducer");

        if (expressionRef.isEmpty()) {
            return "";
        }

        // 获取被引用的表达式
        String baseExpression = expressionMap.get(expressionRef);
        if (baseExpression == null || baseExpression.isEmpty()) {
            log.error("Referenced expression not found: " + expressionRef);
            return "";
        }

        // 应用reduce操作
        switch (reducer.toLowerCase()) {
            case "last":
            case "avg":
                return "avg(" + baseExpression + ")";
            case "sum":
                return "sum(" + baseExpression + ")";
            case "min":
                return "min(" + baseExpression + ")";
            case "max":
                return "max(" + baseExpression + ")";
            case "count":
                return "count(" + baseExpression + ")";
            default:
                return baseExpression;
        }
    }

    /**
     * 获取比较操作符
     */
    private static String getComparisonOperator(String evalType) {
        switch (evalType.toLowerCase()) {
            case "gt": return ">";
            case "lt": return "<";
            case "eq": return "==";
            case "ne": return "!=";
            case "gte": return ">=";
            case "lte": return "<=";
            default: return ">";
        }
    }


    /**
     * 将data转换为列表
     */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> convertDataToList(Object data) {
        if (data instanceof List) {
            return (List<Map<String, Object>>) data;
        } else if (data instanceof String) {
            try {
                return objectMapper.readValue((String) data, new TypeReference<List<Map<String, Object>>>() {});
            } catch (Exception e) {
                log.error("Failed to parse data as JSON string: {}", e.getMessage(), e);
            }
        }
        return Collections.emptyList();
    }

    /**
     * 从数据项获取model
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> getModel(Map<String, Object> dataItem) {
        if (dataItem.containsKey("model")) {
            Object model = dataItem.get("model");
            if (model instanceof Map) {
                return (Map<String, Object>) model;
            } else if (model instanceof String) {
                try {
                    return objectMapper.readValue((String) model, new TypeReference<Map<String, Object>>() {});
                } catch (Exception e) {
                    log.error("Failed to parse model string: {}", e.getMessage(), e);
                }
            }
        }
        return Collections.emptyMap();
    }

    /**
     * 从Map中获取字符串值
     */
    private static String getStringValue(Map<String, Object> map, String key) {
        if (map != null && map.containsKey(key)) {
            Object value = map.get(key);
            return value != null ? value.toString() : "";
        }
        return "";
    }

    /**
     * 从model构建表达式
     */
    @SuppressWarnings("unchecked")
    private static String buildExpressionFromModel(Map<String, Object> model, Map<String, String> expressionMap) {
        String type = getStringValue(model, "type");

        if ("reduce".equals(type)) {
            return buildReduceExpression(model, expressionMap);
        } else if ("threshold".equals(type)) {
            return buildThresholdExpression(model, expressionMap);
        }

        return "";
    }

    /**
     * 构建threshold表达式
     */
    @SuppressWarnings("unchecked")
    private static String buildThresholdExpression(Map<String, Object> model, Map<String, String> expressionMap) {
        String expressionRef = getStringValue(model, "expression");

        if (expressionRef.isEmpty()) {
            return "";
        }

        // 获取被引用的表达式
        String baseExpression = expressionMap.get(expressionRef);
        if (baseExpression == null || baseExpression.isEmpty()) {
            System.err.println("Referenced expression not found: " + expressionRef);
            return "";
        }

        // 提取阈值条件
        Object conditionsObj = model.get("conditions");
        if (conditionsObj instanceof List) {
            List<Map<String, Object>> conditions = (List<Map<String, Object>>) conditionsObj;
            if (!conditions.isEmpty()) {
                Map<String, Object> firstCondition = conditions.get(0);
                Object evaluatorObj = firstCondition.get("evaluator");
                if (evaluatorObj instanceof Map) {
                    Map<String, Object> evaluator = (Map<String, Object>) evaluatorObj;
                    String evalType = getStringValue(evaluator, "type");
                    Object paramsObj = evaluator.get("params");

                    String threshold = "0";
                    if (paramsObj instanceof List) {
                        List<Object> params = (List<Object>) paramsObj;
                        if (!params.isEmpty()) {
                            threshold = params.get(0).toString();
                        }
                    }

                    String operator = getComparisonOperator(evalType);
                    return baseExpression + " " + operator + " " + threshold;
                }
            }
        }

        // 默认比较
        return baseExpression + " > 0";
    }

    // 其他方法保持不变...
    private static String convertDuration(String grafanaDuration) {
        if (grafanaDuration == null || grafanaDuration.isEmpty()) {
            return "0s";
        }
        return grafanaDuration;
    }

    private static Map<String, String> extractLabels(GrafanaAlertRule grafanaRule) {
        Map<String, String> labels = new HashMap<>();

        if (grafanaRule.getLabels() != null) {
            labels.putAll(grafanaRule.getLabels());
        }

        if (grafanaRule.getGrafanaAlert() != null) {
            Map<String, Object> grafanaAlert = grafanaRule.getGrafanaAlert();
            if (grafanaAlert.containsKey("labels")) {
                Object labelsObj = grafanaAlert.get("labels");
                if (labelsObj instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, String> alertLabels = (Map<String, String>) labelsObj;
                    labels.putAll(alertLabels);
                }
            }
        }

        if (!labels.containsKey("severity")) {
            labels.put("severity", "warning");
        }

        labels.put("converted_from", "grafana");

        return labels;
    }

    /**
     * 转换间隔时间格式
     */
    private static String convertInterval(String grafanaInterval) {
        if (grafanaInterval == null || grafanaInterval.isEmpty()) {
            return "1m";
        }
        return grafanaInterval;
    }

    /**
     * 提取注解
     */
    private static Map<String, String> extractAnnotations(GrafanaAlertRule grafanaRule) {
        Map<String, String> annotations = new HashMap<>();

        // 使用顶层的annotations
        if (grafanaRule.getAnnotations() != null) {
            annotations.putAll(grafanaRule.getAnnotations());
        }

        // 使用grafana_alert中的annotations（如果存在）
        if (grafanaRule.getGrafanaAlert() != null) {
            Map<String, Object> grafanaAlert = grafanaRule.getGrafanaAlert();
            if (grafanaAlert.containsKey("annotations")) {
                Object annotationsObj = grafanaAlert.get("annotations");
                if (annotationsObj instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, String> alertAnnotations = (Map<String, String>) annotationsObj;
                    annotations.putAll(alertAnnotations);
                }
            }
        }

        // 确保必要的注解存在
        if (!annotations.containsKey("summary") && grafanaRule.getTitle() != null) {
            annotations.put("summary", grafanaRule.getTitle() + " is firing");
        }

        return annotations;
    }

    /**
     * 清理Prometheus表达式
     */
    private static String cleanPrometheusExpression(String expr) {
        if (expr == null) {
            return "";
        }

        return expr.replace("$__interval", "5m")
                  .replace("$timeFilter", "")
                  .replaceAll("\\$[a-zA-Z_][a-zA-Z0-9_]*", "")
                  .replaceAll("\\s+", " ")
                  .trim();
    }

    /**
     * 将Grafana告警规则转换为通用告警格式
     */
    private static CommonAlert convertToCommonAlert(GrafanaAlertRule grafanaRule) {
        if (grafanaRule == null) {
            return null;
        }

        CommonAlert commonAlert = new CommonAlert();

        // 设置告警名称
        String title = grafanaRule.getTitle();
        if (title == null && grafanaRule.getGrafanaAlert() != null) {
            title = (String) grafanaRule.getGrafanaAlert().get("title");
        }
        commonAlert.setAlertName(title != null ? title : "Unnamed-Alert");

        // 转换表达式
        String promExpr = convertExpression(grafanaRule);
        commonAlert.setExpr(cleanPrometheusExpression(promExpr));

        // 转换持续时间
        String forDuration = grafanaRule.getForDuration();
        if (forDuration == null && grafanaRule.getGrafanaAlert() != null) {
            forDuration = "2m"; // 默认值
        }
        commonAlert.setDuration(convertDuration(forDuration));

        // 设置标签和注解
        commonAlert.setLabels(extractLabels(grafanaRule));
        commonAlert.setAnnotations(extractAnnotations(grafanaRule));

        return commonAlert;
    }

    /**
     * 直接转换Grafana规则到Prometheus规则
     */
    private static PrometheusAlertRule convertGrafanaToPrometheus(GrafanaAlertRule grafanaRule) {
        CommonAlert commonAlert = convertToCommonAlert(grafanaRule);
        if (commonAlert == null) {
            return null;
        }
        return convertToPrometheusRule(commonAlert);
    }

    /**
     * 将通用告警格式转换为Prometheus告警规则
     */
    private static PrometheusAlertRule convertToPrometheusRule(CommonAlert commonAlert) {
        if (commonAlert == null) {
            return null;
        }

        PrometheusAlertRule promRule = new PrometheusAlertRule();

        promRule.setAlert(commonAlert.getAlertName());
        promRule.setExpr(commonAlert.getExpr());
        promRule.setFor_(commonAlert.getDuration());
        promRule.setLabels(commonAlert.getLabels());
        promRule.setAnnotations(commonAlert.getAnnotations());

        return promRule;
    }
}