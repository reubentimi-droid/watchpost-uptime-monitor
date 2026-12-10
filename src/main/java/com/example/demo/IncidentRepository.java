package com.example.demo;

import java.util.List;

import com.google.cloud.spring.data.datastore.repository.DatastoreRepository;

public interface IncidentRepository extends DatastoreRepository<Incident, Long> {

	List<Incident> findByOwnerId(Long ownerId);

	List<Incident> findByMonitorId(Long monitorId);
}
