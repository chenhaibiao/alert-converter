package com.alert.converter.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 阈值条件类
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ThresholdCondition {
    private String operator;
    private String value;
}