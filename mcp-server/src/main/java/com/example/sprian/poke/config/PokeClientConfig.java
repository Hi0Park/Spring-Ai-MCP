package com.example.sprian.poke.config;

import com.example.sprian.poke.PokeAPIs;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.annotation.PostConstruct;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import retrofit2.Retrofit;
import retrofit2.converter.jackson.JacksonConverterFactory;
import retrofit2.converter.scalars.ScalarsConverterFactory;

@Configuration
@ConfigurationProperties(prefix = "external.api.poke")
@Setter
@Slf4j
public class PokeClientConfig {
    private String url;

    @PostConstruct
    public void init() {
        log.info("PokeAPI Base URL: {}", url);
    }

    @Bean(name = "pokeRetrofit")
    public Retrofit pokeRetrofit(OkHttpClient okHttpClient) {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        return new Retrofit.Builder()
                .baseUrl(url)
                .addConverterFactory(ScalarsConverterFactory.create())
                .addConverterFactory(JacksonConverterFactory.create(objectMapper))
                .client(okHttpClient)
                .build();
    }

    @Bean
    public PokeAPIs pokeAPIs(@Qualifier("pokeRetrofit") Retrofit retrofit) {
        return retrofit.create(PokeAPIs.class);
    }
}

