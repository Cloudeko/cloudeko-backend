package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Label;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.account.internal.Account;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.schema.protobuf.Action;
import dev.cloudeko.schema.protobuf.ActionOptions;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.TableForeignKeyOptions;
import dev.cloudeko.schema.protobuf.TriggerOptions;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

class CollectionCheck {

  private static final int MAX_NAME_LENGTH = 150;
  private static final int MAX_ID_LENGTH = 100;
  private static final int MAX_ACCOUNT_LENGTH = 63;
  private static final int MAX_IDENTIFIER_LENGTH = 320;
  private static final Pattern TRIGGER = Pattern.compile("[a-z][a-z0-9_-]{0,62}");
  private static final Pattern PERMISSION = Pattern.compile("(?=.{3,50}$)[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+");
  private static final Set<Rule.Action> INVALID_ACTIONS = Set.of(Rule.Action.ACTION_UNSPECIFIED,
      Rule.Action.UNRECOGNIZED);
  private static final String TIMESTAMP = ".google.protobuf.Timestamp";

  private final CollectionMessage message;

  CollectionCheck(CollectionMessage message) {
    this.message = message;
  }

  void check() {
    checkCondition(message.getName().length() <= MAX_NAME_LENGTH, "must have a name of at most " + MAX_NAME_LENGTH
        + " characters.");
    checkTable();
    message.getFields().forEach(this::checkColumn);
    checkId();
    message.getOptions().getRuleList().forEach(this::checkRule);
    message.getRules().forEach(rule -> rule.filter().getFields().forEach(name -> getField("rule.filter", name)));
    message.getOptions().getPermissionsList().forEach(this::checkPermission);
    checkParent();
    checkAccount();
    checkTriggers();
    checkExpiry();
  }

  private void checkTable() {
    checkCondition(message.getTable().getSchema().isEmpty(), "must not set 'schema': the service has a schema of its own.");
    for (TriggerOptions trigger : message.getTable().getTriggerList()) {
      Stream<ActionOptions> actions = trigger.getActionsList().stream();
      checkCondition(actions.allMatch(ActionOptions::hasAssert), "has the table trigger '" + trigger.getName() + "'"
          + " with an action other than 'assert'. Write other records in a batch, or with a trigger of the"
          + " collection.");
    }
    for (TableForeignKeyOptions key : message.getTable().getForeignKeyList()) {
      checkCondition(key.getOnUpdate() == Action.ACTION_UNSPECIFIED, "must not set 'on_update' of a foreign key.");
    }
  }

  private void checkColumn(FieldDescriptorProto field) {
    ColumnOptions column = message.getColumn(field);
    checkCondition(!column.getIgnore(), "must not set 'ignore' of the field '" + field.getName() + "'.");
    checkCondition(column.getForeignKey().getOnUpdate() == Action.ACTION_UNSPECIFIED, "must not set 'on_update' of the"
        + " field '"
        + field.getName() + "'.");
    checkCondition(!column.getPrimaryKey() || field.getName().equals(Collection.ID), "must not have the field '" + field
        .getName() + "' in its primary key, which is the field 'id' alone.");
  }

  private void checkId() {
    FieldDescriptorProto id = getField("(cloudeko.backend.v1.collection)", Collection.ID);
    FieldDescriptorProto etag = getField("(cloudeko.backend.v1.collection)", Collection.ETAG);
    int length = message.getColumn(id).getText().getLength();
    checkCondition(isText(id) && message.getColumn(id).getPrimaryKey() && length > 0 && length <= MAX_ID_LENGTH,
        "must have the string field 'id' as its primary key, with a 'text.length' of at most " + MAX_ID_LENGTH + ".");
    checkCondition(isText(etag), "must have a string field 'etag'.");
  }

  private void checkRule(Rule rule) {
    checkCondition(rule.getActionsCount() > 0 && Collections.disjoint(rule.getActionsList(), INVALID_ACTIONS),
        "has a rule without an action.");
    checkCondition(message.isAccount() || !rule.getActionsList().contains(Rule.Action.MANAGE), "must not have a rule for the"
        + " action 'MANAGE', because its records are not accounts.");
    boolean hasCondition = !rule.getPermission().isEmpty() || !rule.getFilter().isBlank();
    checkCondition(hasCondition || rule.getEveryAccount(), "has a rule without a permission and without a filter. Set"
        + " 'rule.every_account' to allow its actions for every account.");
    checkCondition(!hasCondition || !rule.getEveryAccount(), "must not set 'rule.every_account' in a rule with a permission or"
        + " a filter.");
    checkCondition(!rule.getPermission().isEmpty() || rule.getField().isEmpty(), "must set 'rule.permission' in a rule with"
        + " 'rule.field'.");
    checkCondition(!rule.getField().isEmpty() || rule.getCollection().isEmpty(), "must set 'rule.field' in a rule with"
        + " 'rule.collection'.");
    if (!rule.getPermission().isEmpty()) {
      checkPermission(rule.getPermission());
    }
    if (!rule.getField().isEmpty()) {
      checkText("rule.field", rule.getField());
    }
  }

  private void checkPermission(String permission) {
    checkCondition(PERMISSION.matcher(permission).matches(), "has the permission '" + permission + "', but a"
        + " permission must have 3 to 50 characters and at least two lower-case names with a period between"
        + " them, such as 'alarms.export'.");
  }

  private void checkParent() {
    if (message.getOptions().hasParent()) {
      checkCondition(!message.getOptions().getParent().getCollection().isEmpty(), "must set 'parent.collection'.");
      checkText("parent.field", message.getOptions().getParent().getField());
    }
  }

  private void checkAccount() {
    if (!message.isAccount()) {
      return;
    }
    for (String name : List.of(Account.USERNAME, Account.EMAIL)) {
      checkText("type", name);
      int length = message.getColumn(getField("type", name)).getText().getLength();
      checkCondition(length > 0 && length <= MAX_IDENTIFIER_LENGTH, "must have the field '" + name + "' with a 'text.length' of"
          + " at most " + MAX_IDENTIFIER_LENGTH + ", because its records are accounts.");
    }
    FieldDescriptorProto disabledField = getField("type", "disabled");
    checkCondition(disabledField.getLabel() != Label.LABEL_REPEATED && disabledField.getType() == Type.TYPE_BOOL,
        "must have a bool field 'disabled',"
            + " because its records are accounts.");
    message.getFields().stream().filter(field -> field.getName().equals("display_name")).forEach(field -> checkCondition(isText(
        field), "must have a string in the field 'display_name', because its records are accounts."));
    checkCondition(message.getColumn(getField("type", Collection.ID)).getText().getLength() <= MAX_ACCOUNT_LENGTH,
        "must have the field 'id' with a 'text.length' of at most " + MAX_ACCOUNT_LENGTH
            + ", because its records are accounts.");
    checkCondition(message.getOptions().getExpireField().isEmpty(), "must not set 'expire_field', because its records are"
        + " accounts.");
    checkCondition(!message.getOptions().hasParent(), "must not set 'parent', because its records are accounts.");
  }

  private void checkTriggers() {
    Set<String> triggers = new HashSet<>();
    for (String trigger : message.getOptions().getTriggersList()) {
      checkCondition(TRIGGER.matcher(trigger).matches(), "has the trigger '" + trigger + "', but the name of a trigger"
          + " must consist of lower-case letters, digits, hyphens, and underscores, and start with a letter.");
      checkCondition(triggers.add(trigger), "has the trigger '" + trigger + "' twice.");
    }
  }

  private void checkExpiry() {
    String name = message.getOptions().getExpireField();
    if (!name.isEmpty()) {
      FieldDescriptorProto field = getField("expire_field", name);
      checkCondition(field.getLabel() != Label.LABEL_REPEATED && field.getTypeName().equals(TIMESTAMP),
          "must have a time in the field '" + name
              + "' of 'expire_field'.");
    }
  }

  private void checkText(String option, String name) {
    checkCondition(isText(getField(option, name)), "must have a string in the field '" + name + "' of '" + option + "'.");
  }

  private FieldDescriptorProto getField(String option, String name) {
    Stream<FieldDescriptorProto> fields = message.getFields().stream().filter(field -> field.getName().equals(name));
    return fields.findFirst().orElseThrow(() -> new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '"
        + message.getName() + "' has no field '" + name + "', which '" + option + "' requires."));
  }

  private boolean isText(FieldDescriptorProto field) {
    return field.getLabel() != Label.LABEL_REPEATED && field.getType() == Type.TYPE_STRING;
  }

  private void checkCondition(boolean isValid, String reason) {
    if (!isValid) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '" + message.getName() + "' " + reason);
    }
  }
}
