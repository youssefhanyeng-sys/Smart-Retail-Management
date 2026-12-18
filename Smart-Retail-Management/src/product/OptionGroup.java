package product;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class OptionGroup {
    private final String groupId;
    private String groupName;
    private final int minSelections;
    private final int maxSelections;
    private final boolean required;
    private final List<DrinkOption> options;

    public OptionGroup(String groupId, String groupName, int minSelections,
                       int maxSelections, boolean required, List<DrinkOption> options) {
        if (groupId == null || groupId.isBlank()) {
            throw new IllegalArgumentException("Group ID is required");
        }
        if (groupName == null || groupName.isBlank()) {
            throw new IllegalArgumentException("Group name is required");
        }
        if (minSelections < 0 || maxSelections < minSelections || maxSelections < 1) {
            throw new IllegalArgumentException("Invalid min/max selections");
        }
        if (required && minSelections < 1) {
            throw new IllegalArgumentException("A required group needs minSelections >= 1");
        }
        if (options == null || options.isEmpty()) {
            throw new IllegalArgumentException("A group needs at least one option");
        }
        this.groupId = groupId;
        this.groupName = groupName.trim();
        this.minSelections = minSelections;
        this.maxSelections = maxSelections;
        this.required = required;
        this.options = new ArrayList<>(options);
    }

    public String getGroupId() { return groupId; }
    public String getGroupName() { return groupName; }
    public int getMinSelections() { return minSelections; }
    public int getMaxSelections() { return maxSelections; }
    public boolean isRequired() { return required; }

    public List<DrinkOption> getOptions() {
        return Collections.unmodifiableList(options);
    }

    /**
     * selected: optionId -> count. Checks membership, each option's max,
     * and the group's total min/max (e.g. exactly one milk).
     */
    public boolean validateSelection(Map<String, Integer> selected) {
        Map<String, Integer> sel = selected == null ? Collections.emptyMap() : selected;
        int total = 0;
        for (Map.Entry<String, Integer> e : sel.entrySet()) {
            int count = e.getValue() == null ? 0 : e.getValue();
            if (count == 0) continue;
            DrinkOption option = findOption(e.getKey());
            if (option == null || !option.validateSelection(count)) {
                return false;
            }
            total += count;
        }
        return total >= minSelections && total <= maxSelections;
    }

    private DrinkOption findOption(String optionId) {
        for (DrinkOption o : options) {
            if (o.getOptionId().equals(optionId)) return o;
        }
        return null;
    }
}