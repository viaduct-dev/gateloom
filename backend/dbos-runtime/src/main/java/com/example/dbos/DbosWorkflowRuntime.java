package com.example.dbos;

import dev.dbos.transact.DBOS;
import dev.dbos.transact.config.DBOSConfig;
import dev.dbos.transact.context.WorkflowOptions;
import dev.dbos.transact.workflow.Workflow;
import dev.viaduct.persistence.dbos.DbosTransactions;
import dev.viaduct.persistence.runtime.db.DbTransactions;
import java.util.UUID;
import javax.sql.DataSource;

/** Keeps DBOS's Kotlin 2.4 implementation outside Gateloom's Kotlin 2.1 compiler classpath. */
public final class DbosWorkflowRuntime implements AutoCloseable {
    private final DBOS dbos;
    private PersonMergeWorkflow workflow;

    public DbosWorkflowRuntime(DataSource dataSource, String appVersion) {
        dbos = new DBOS(
                DBOSConfig.defaults("gateloom")
                        .withDataSource(dataSource)
                        .withDatabaseSchema("dbos")
                        .withAppVersion(appVersion));
    }

    public DbTransactions transactions(DataSource dataSource) {
        return new DbosTransactions(dbos, dataSource);
    }

    public void registerPersonMerge(PersonMergeOperation operation) {
        if (workflow != null) {
            throw new IllegalStateException("Person merge workflow is already registered");
        }
        workflow = dbos.registerProxy(PersonMergeWorkflow.class, new PersonMergeWorkflowImpl(operation));
        dbos.launch();
    }

    public boolean merge(String targetPersonId, String sourcePersonId) {
        if (workflow == null) {
            throw new IllegalStateException("Person merge workflow has not been registered");
        }
        try (var ignored = new WorkflowOptions(UUID.randomUUID().toString()).setContext()) {
            return workflow.merge(targetPersonId, sourcePersonId);
        }
    }

    @Override
    public void close() {
        dbos.close();
    }

    @FunctionalInterface
    public interface PersonMergeOperation {
        boolean merge(String targetPersonId, String sourcePersonId);
    }

    public interface PersonMergeWorkflow {
        boolean merge(String targetPersonId, String sourcePersonId);
    }

    private record PersonMergeWorkflowImpl(PersonMergeOperation operation) implements PersonMergeWorkflow {
        @Workflow
        @Override
        public boolean merge(String targetPersonId, String sourcePersonId) {
            return operation.merge(targetPersonId, sourcePersonId);
        }
    }
}
