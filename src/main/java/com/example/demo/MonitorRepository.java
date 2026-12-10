package com.example.demo;

import java.util.List;

import com.google.cloud.spring.data.datastore.repository.DatastoreRepository;

public interface MonitorRepository extends DatastoreRepository<Monitor, Long> {

	List<Monitor> findByOwnerId(Long ownerId);

	List<Monitor> findByHeartbeatToken(String heartbeatToken);
}
