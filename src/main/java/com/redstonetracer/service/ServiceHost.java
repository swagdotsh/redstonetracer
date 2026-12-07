package com.redstonetracer.service;

import org.jspecify.annotations.Nullable;

public interface ServiceHost {
	@Nullable ServerServices servicesAt(String ip);

	String serviceHostName(String ip);

	void servicesChanged();
}
