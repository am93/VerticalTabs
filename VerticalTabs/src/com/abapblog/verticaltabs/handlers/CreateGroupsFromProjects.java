package com.abapblog.verticaltabs.handlers;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

/** "Create Groups from Projects" - one group per project for the ungrouped tabs. */
public class CreateGroupsFromProjects extends AbstractHandler {

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		GroupActions.createGroupsFromProjects();
		return null;
	}

}
