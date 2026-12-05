package com.cloudOps.deploymentService.graphql;

import com.cloudOps.deploymentService.config.GraphQLScalarConfig;
import com.cloudOps.deploymentService.dto.DeploymentLogPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentLogResponse;
import com.cloudOps.deploymentService.dto.DeploymentPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.dto.DeploymentStepResponse;
import com.cloudOps.deploymentService.dto.TriggerDeploymentInput;
import com.cloudOps.deploymentService.enums.DeploymentStatus;
import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.enums.LogLevel;
import graphql.GraphQLContext;
import graphql.schema.GraphQLArgument;
import graphql.schema.GraphQLEnumType;
import graphql.schema.GraphQLEnumValueDefinition;
import graphql.schema.GraphQLFieldDefinition;
import graphql.schema.GraphQLInputObjectType;
import graphql.schema.GraphQLObjectType;
import graphql.schema.GraphQLScalarType;
import graphql.schema.GraphQLSchema;
import graphql.schema.GraphQLTypeUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.graphql.test.autoconfigure.GraphQlTest;
import org.springframework.core.ResolvableType;
import org.springframework.graphql.data.GraphQlArgumentBinder;
import org.springframework.graphql.execution.GraphQlSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.validation.BindException;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@GraphQlTest(useDefaultFilters = false)
@ContextConfiguration(classes = GraphQLScalarConfig.class)
@ActiveProfiles("test")
class DeploymentGraphQlContractTest {

    @Autowired
    private GraphQlSource graphQlSource;

    @Test
    void initializesSchemaWithOnlyTheRequestedOperations() {
        GraphQLSchema schema = graphQlSource.schema();

        assertFields(schema.getQueryType(), "deployment:Deployment", "deployments:DeploymentPage!");
        assertFields(schema.getMutationType(),
                "triggerDeployment:Deployment!", "cancelDeployment:Deployment!", "retryDeployment:Deployment!");
        assertThat(schema.getSubscriptionType()).isNull();

        assertArguments(schema.getQueryType().getFieldDefinition("deployment"), "id:ID!");
        assertArguments(schema.getMutationType().getFieldDefinition("triggerDeployment"),
                "input:TriggerDeploymentInput!");
        assertArguments(schema.getMutationType().getFieldDefinition("cancelDeployment"), "id:ID!");
        assertArguments(schema.getMutationType().getFieldDefinition("retryDeployment"), "id:ID!");
    }

    @Test
    void matchesDomainEnums() {
        assertEnum(DeploymentStatus.class);
        assertEnum(DeploymentStepStatus.class);
        assertEnum(LogLevel.class);
    }

    @Test
    void exposesOnlyRequiredTriggerFieldsAndBindsUuidStrings() throws BindException {
        GraphQLInputObjectType input = graphQlSource.schema().getTypeAs("TriggerDeploymentInput");
        assertThat(input.getFieldDefinitions())
                .extracting(field -> field.getName() + ":" + GraphQLTypeUtil.simplePrint(field.getType()))
                .containsExactlyInAnyOrder("projectId:ID!", "environmentId:ID!", "branch:String!");
        assertThat(componentNames(TriggerDeploymentInput.class))
                .containsExactlyInAnyOrder("projectId", "environmentId", "branch");

        UUID projectId = UUID.fromString("3a82ca60-f01d-4b8d-8be7-1c8923ed1a01");
        UUID environmentId = UUID.fromString("3a82ca60-f01d-4b8d-8be7-1c8923ed1a02");
        Map<String, String> arguments = Map.of(
                "projectId", projectId.toString(), "environmentId", environmentId.toString(), "branch", "main");
        GraphQlArgumentBinder binder = new GraphQlArgumentBinder();
        ResolvableType inputType = ResolvableType.forClass(TriggerDeploymentInput.class);

        assertThat(binder.bind(arguments, false, inputType))
                .isEqualTo(new TriggerDeploymentInput(projectId, environmentId, "main"));
        assertThatThrownBy(() -> binder.bind(
                Map.of("projectId", "invalid", "environmentId", environmentId.toString(), "branch", "main"),
                false, inputType)).isInstanceOf(BindException.class);
    }

    @Test
    void matchesResponseDtosAndFieldNullability() {
        GraphQLSchema schema = graphQlSource.schema();

        GraphQLObjectType deployment = schema.getObjectType("Deployment");
        assertResponse(deployment, DeploymentResponse.class, List.of("steps:[DeploymentStep!]!", "logs:DeploymentLogPage!"),
                "deploymentId:ID!", "organizationId:ID!", "projectId:ID!", "environmentId:ID!", "branch:String!",
                "commitSha:String", "createdBy:String!", "status:DeploymentStatus!", "createdAt:String!",
                "startedAt:String", "finishedAt:String");
        assertArguments(deployment.getFieldDefinition("steps"));
        assertResponse(schema.getObjectType("DeploymentStep"), DeploymentStepResponse.class, List.of(),
                "deploymentStepId:ID!", "name:String!", "stepOrder:Int!", "status:DeploymentStepStatus!",
                "startedAt:String", "finishedAt:String");
        assertResponse(schema.getObjectType("DeploymentLog"), DeploymentLogResponse.class, List.of(),
                "deploymentLogId:ID!", "level:LogLevel!", "message:String!", "timestamp:String!");
    }

    @Test
    void matchesPaginationDtosAndDefaults() {
        GraphQLSchema schema = graphQlSource.schema();
        GraphQLFieldDefinition deployments = schema.getQueryType().getFieldDefinition("deployments");
        GraphQLFieldDefinition logs = schema.getObjectType("Deployment").getFieldDefinition("logs");

        assertArguments(deployments, "projectId:ID!", "page:Int", "size:Int");
        assertArguments(logs, "page:Int", "size:Int");
        assertPaginationDefaults(deployments, 20);
        assertPaginationDefaults(logs, 50);
        assertPage(schema.getObjectType("DeploymentPage"), DeploymentPageResponse.class, "content:[Deployment!]!");
        assertPage(schema.getObjectType("DeploymentLogPage"), DeploymentLogPageResponse.class, "content:[DeploymentLog!]!");
    }

    @Test
    void serializesLongTotalsBeyondTheGraphQlIntRange() {
        long total = 3_000_000_000L;
        GraphQLScalarType longType = graphQlSource.schema().getTypeAs("Long");
        Object serialized = longType.getCoercing().serialize(total, GraphQLContext.getDefault(), Locale.ROOT);

        assertThat(serialized).isEqualTo(total);
    }

    private void assertEnum(Class<? extends Enum<?>> javaType) {
        GraphQLEnumType graphQlType = graphQlSource.schema().getTypeAs(javaType.getSimpleName());
        assertThat(graphQlType.getValues())
                .extracting(GraphQLEnumValueDefinition::getName)
                .containsExactlyInAnyOrderElementsOf(Arrays.stream(javaType.getEnumConstants()).map(Enum::name).toList());
    }

    private static void assertPage(GraphQLObjectType type, Class<?> dto, String content) {
        assertResponse(type, dto, List.of(), content, "page:Int!", "size:Int!", "totalElements:Long!",
                "totalPages:Int!", "hasNext:Boolean!", "hasPrevious:Boolean!");
    }

    private static void assertResponse(GraphQLObjectType type, Class<?> dto, List<String> nested, String... fields) {
        assertFields(type, Stream.concat(Arrays.stream(fields), nested.stream()).toArray(String[]::new));
        assertThat(componentNames(dto)).containsExactlyInAnyOrderElementsOf(
                Arrays.stream(fields).map(field -> field.substring(0, field.indexOf(':'))).toList());
    }

    private static List<String> componentNames(Class<?> dto) {
        return Arrays.stream(dto.getRecordComponents()).map(RecordComponent::getName).toList();
    }

    private static void assertFields(GraphQLObjectType type, String... expected) {
        assertThat(type.getFieldDefinitions())
                .extracting(field -> field.getName() + ":" + GraphQLTypeUtil.simplePrint(field.getType()))
                .containsExactlyInAnyOrder(expected);
    }

    private static void assertArguments(GraphQLFieldDefinition field, String... expected) {
        assertThat(field.getArguments())
                .extracting(argument -> argument.getName() + ":" + GraphQLTypeUtil.simplePrint(argument.getType()))
                .containsExactlyInAnyOrder(expected);
    }

    private static void assertPaginationDefaults(GraphQLFieldDefinition field, int size) {
        assertThat(GraphQLArgument.<Integer>getArgumentDefaultValue(field.getArgument("page"))).isEqualTo(0);
        assertThat(GraphQLArgument.<Integer>getArgumentDefaultValue(field.getArgument("size"))).isEqualTo(size);
    }
}
