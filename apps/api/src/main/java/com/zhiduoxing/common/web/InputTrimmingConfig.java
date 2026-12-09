package com.zhiduoxing.common.web;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.io.IOException;
import org.springframework.beans.propertyeditors.StringTrimmerEditor;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;

/** 服务端对所有文本输入去除首尾空白后再校验长度（API 设计 2.2）：覆盖 JSON 请求体和查询 / 路径参数。 */
@Configuration
public class InputTrimmingConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer trimmingStringDeserializer() {
        SimpleModule module = new SimpleModule("trimming-strings");
        module.addDeserializer(
                String.class,
                new StringDeserializer() {
                    @Override
                    public String deserialize(JsonParser parser, DeserializationContext context)
                            throws IOException {
                        String value = super.deserialize(parser, context);
                        return value == null ? null : value.strip();
                    }
                });
        return builder -> builder.modulesToInstall(module);
    }

    /** 查询 / 路径参数去除首尾空白；空白字符串保留为空串，交给校验注解判断。 */
    @ControllerAdvice
    static class TrimmingBinderAdvice {

        @InitBinder
        void trimStrings(WebDataBinder binder) {
            binder.registerCustomEditor(String.class, new StringTrimmerEditor(false));
        }
    }
}
