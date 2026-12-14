package com.nextify.blog.interceptor;

import com.nextify.blog.common.ResultCode;
import com.nextify.blog.common.annotaion.PublicApi;
import com.nextify.blog.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Component
public class AuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
         //非Controller 路由 交由MVC抛404
         if(!(handler instanceof HandlerMethod hm))
             return true;
         // 带有PublicApi注解直接放行
         if(hm.hasMethodAnnotation(PublicApi.class)
             || AnnotationUtils.findAnnotation(hm.getBeanType(), PublicApi.class) != null)
             return true;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }
        return true;

    }
}
