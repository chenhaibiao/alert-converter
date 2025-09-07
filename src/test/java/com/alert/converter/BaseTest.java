package com.alert.converter;

import com.alert.converter.service.Converter;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import javax.annotation.Resource;

@RunWith(SpringRunner.class)
@SpringBootTest(classes = Application.class)
public class BaseTest {

    @Resource
    Converter converter;
    @Test
    public void test() {
        converter.converter();
    }

}