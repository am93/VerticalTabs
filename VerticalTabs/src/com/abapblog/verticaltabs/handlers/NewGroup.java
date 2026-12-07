package com.abapblog.verticaltabs.handlers;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

/** "New Group..." - creates a user group for the project of the selected tab or group. */
public class NewGroup extends AbstractHandler {

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		GroupActions.newGroup(GroupActions.selectedNodes());
		return null;
	}

}
