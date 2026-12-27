package com.clutterseller.photo;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class PhotoConfiguration {

	@Bean
	PhotoStorage photoStorage(PhotoProperties properties) {
		return new FileSystemPhotoStorage(properties.storageDir());
	}

}
