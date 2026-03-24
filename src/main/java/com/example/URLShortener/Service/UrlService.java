package com.example.URLShortener.Service;

import com.example.URLShortener.Entity.UrlMapping;
import com.example.URLShortener.Repository.UrlRepository;
import com.example.URLShortener.Util.ShortCodeGenerator;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Service
public class UrlService {
    private final UrlRepository repository;
    private final RedisTemplate<String, String> redisTemplate;

    public UrlService(UrlRepository repository,
                      RedisTemplate<String, String> redisTemplate) {
        this.repository = repository;
        this.redisTemplate = redisTemplate;
    }

    public String shortenUrl(String originalUrl) {

        return repository.findByOriginalUrl(originalUrl)
                .map(UrlMapping::getShortCode)
                .orElseGet(() -> {

                    String shortCode;

                    do {
                        shortCode = ShortCodeGenerator.generate();
                    } while (repository.findByShortCode(shortCode).isPresent());

                    UrlMapping mapping = new UrlMapping();
                    mapping.setOriginalUrl(originalUrl);
                    mapping.setShortCode(shortCode);
                    mapping.setClickCount(0);
                    mapping.setExpiryDate(LocalDateTime.now().plusDays(7));

                    repository.save(mapping);

                    // Save in Redis
                    redisTemplate.opsForValue()
                            .set(shortCode, originalUrl, 7, TimeUnit.DAYS);

                    return shortCode;
                });
    }

    public String getOriginalUrl(String shortCode) {

        // 1. Check Redis
        String cachedUrl = redisTemplate.opsForValue().get(shortCode);

        if (cachedUrl != null) {
            return cachedUrl;
        }

        // 2. Fetch from DB
        UrlMapping mapping = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new RuntimeException("URL not found"));

        // 3. Expiry check
        if (mapping.getExpiryDate() != null &&
                mapping.getExpiryDate().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("URL expired");
        }

        // 4. Cache in Redis
        redisTemplate.opsForValue()
                .set(shortCode, mapping.getOriginalUrl(), 7, TimeUnit.DAYS);

        // 5. Track clicks
        mapping.setClickCount(mapping.getClickCount() + 1);
        repository.save(mapping);

        return mapping.getOriginalUrl();
    }
}